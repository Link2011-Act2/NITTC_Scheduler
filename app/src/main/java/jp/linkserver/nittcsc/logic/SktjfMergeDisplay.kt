package jp.linkserver.nittcsc.logic

import jp.linkserver.nittcsc.sktjf.*

internal data class MergeLesson(
    val content: SktjfLessonContent,
    val elective: Boolean? = null,
    val counterpart: SktjfLessonContent? = null,
)

internal data class MergeSlot(
    val day: Int,
    val period: Int,
    val ids: List<String>,
    val status: SktjfLessonReviewStatus,
    val current: List<MergeLesson>,
    val incoming: List<MergeLesson>,
) {
    // 選択科目が複数行に収まらない場合も履修対象は先頭に表示する。
    val currentSummary = current.summary()
    val incomingSummary = incoming.summary()

    private fun List<MergeLesson>.summary() = sortedByDescending { it.elective == true }.joinToString("\n") {
        val prefix = if (it.content.cycle == SktjfCycle.WEEKLY) "" else "${it.content.cycle} "
        prefix + it.content.subject
    }

    fun adopts(choices: Map<String, SktjfConflictChoice>) = ids.isNotEmpty() && ids.all {
        choices[it] == SktjfConflictChoice.APPLY_INCOMING
    }

    fun marker(choices: Map<String, SktjfConflictChoice>) = when {
        status == SktjfLessonReviewStatus.CONFLICT || ids.isEmpty() -> status
        adopts(choices) -> SktjfLessonReviewStatus.AUTOMATIC
        else -> SktjfLessonReviewStatus.PROTECTED
    }
}

/** 同じ枠の選択単位は初期選択と共通。比較する両側に、選択の影響を受けない授業も含める。 */
internal fun SktjfApplyPreview.mergeSlots(source: SktjfDocument? = null): List<MergeSlot> {
    val conditions = source?.lessons.orEmpty().associate { it.id to it.conditions }
    val conflicts = lessonConflicts.associateBy { it.sourceLessonId }
    val reviews = lessonReview.ifEmpty {
        lessonConflicts.map { conflict ->
            val lesson = conflict.incoming
            SktjfLessonReview(conflict.sourceLessonId, lesson.dayOfWeek, lesson.period, lesson.cycle,
                conflict.current?.content, if (conflict.isDeletion) null else lesson, SktjfLessonReviewStatus.CONFLICT)
        }
    }
    val oldGroups = snapshot.selectionGroups.filter {
        it.academicYear == document.academicYear && it.term == document.term &&
            (it.classId == document.classId || timed?.classSwitch == true)
    }
    val selected = oldGroups.mapNotNull { it.selectedLessonId }.toSet()
    val electives = buildMap {
        timed?.selectionGroups?.forEach { group ->
            val chosen = if (group.id in timed.selectionChoices) timed.selectionChoices[group.id]
            else group.lessonIds.firstOrNull { it in selected && !timed.classSwitch }
            group.lessonIds.forEach { put(it, it == chosen) }
        }
    }
    return reviews.groupBy { it.day to it.period }.map { (key, items) ->
        val ids = items.filter { it.status != SktjfLessonReviewStatus.UNCHANGED }.mapNotNull { it.sourceLessonId }.distinct()
        val status = when {
            items.any { it.status == SktjfLessonReviewStatus.CONFLICT } -> SktjfLessonReviewStatus.CONFLICT
            items.any { it.status == SktjfLessonReviewStatus.AUTOMATIC } -> SktjfLessonReviewStatus.AUTOMATIC
            items.any { it.status == SktjfLessonReviewStatus.PROTECTED } -> SktjfLessonReviewStatus.PROTECTED
            else -> SktjfLessonReviewStatus.UNCHANGED
        }
        val current = mutableListOf<MergeLesson>()
        val incoming = mutableListOf<MergeLesson>()
        val replaceClass = timed?.classSwitch == true && items.any { it.incoming != null }
        for (item in items) {
            val id = item.sourceLessonId
            val conflict = conflicts[id]
            val overlap = conflict?.overlappingLocal.orEmpty()
            val next = item.incoming?.let { it.copy(conditions = conditions[id] ?: it.conditions) }
            val previous = item.current ?: overlap.singleOrNull()?.content
            if (overlap.isNotEmpty()) {
                overlap.forEach { local ->
                    current += MergeLesson(local.content, true.takeIf { local.sourceLessonId in selected },
                        next.takeIf { overlap.size == 1 })
                }
            } else if (previous != null) {
                val oldId = conflict?.current?.sourceLessonId ?: id
                val elective = when {
                    oldId in selected -> true
                    oldId in electives && !replaceClass -> false
                    else -> null
                }
                val lesson = MergeLesson(previous, elective, next)
                current += lesson
                if (id == null && !replaceClass) incoming += lesson.copy(counterpart = previous)
            }
            if (next != null) incoming += MergeLesson(next, electives[id], previous.takeIf { overlap.size <= 1 })
        }
        // 毎週の手入力授業に片方の週だけを配信した場合、反対の週はそのまま残る。
        if (!replaceClass) {
            val split = items.mapNotNull { conflicts[it.sourceLessonId] }.filter {
                it.reason == SktjfConflictReason.OVERLAPPING_LOCAL && it.current == null &&
                    it.overlappingLocal.singleOrNull()?.content?.cycle == SktjfCycle.WEEKLY
            }.groupBy { it.overlappingLocal.single() }
            for ((old, changes) in split) {
                val cycle = changes.map { it.incoming.cycle }.distinct().singleOrNull()
                if (cycle == SktjfCycle.A || cycle == SktjfCycle.B) {
                    val other = if (cycle == SktjfCycle.A) SktjfCycle.B else SktjfCycle.A
                    incoming += MergeLesson(old.content.copy(cycle = other), counterpart = old.content)
                }
            }
        }
        fun List<MergeLesson>.ordered() = distinctBy { it.content }.sortedBy { it.content.cycle.ordinal }
        MergeSlot(key.first, key.second, ids, status, current.ordered(), incoming.ordered())
    }.sortedWith(compareBy({ it.day }, { it.period }))
}
