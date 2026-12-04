package jp.linkserver.nittcsc.logic

import kotlin.math.roundToInt

/** 本科2〜5年のコース。表示順はホイールの並びと一致させる。 */
internal enum class NittcCourse { M, E, I, B }

/**
 * 所属選択UIの編集中状態。1年の組と2〜5年のコースを個別に保持し、
 * 学年を行き来しても以前の選択を復元できるようにする。
 * [classId] は常に `1-[1-4]` または `[2-5][MEIB]` のどちらか、未選択なら null になる。
 */
internal data class NittcAffiliationSelection(
    val grade: Int = 1,
    val firstYearClass: Int? = null,
    val course: NittcCourse? = null
) {
    init {
        require(grade in GRADES)
        require(firstYearClass == null || firstYearClass in FIRST_YEAR_CLASSES)
    }

    val isFirstYear: Boolean get() = grade == 1

    val classId: String? get() =
        if (isFirstYear) firstYearClass?.let { "1-$it" } else course?.let { "$grade${it.name}" }

    /** 右側ピッカーの選択肢ラベル。1年は組番号、2〜5年はコース記号。 */
    val classOptions: List<String> get() = classOptionsFor(grade)

    val selectedClassIndex: Int? get() =
        if (isFirstYear) firstYearClass?.let { it - 1 } else course?.ordinal

    /** 範囲外の学年は無視する。組・コースの保持値はそのまま残す。 */
    fun withGrade(next: Int): NittcAffiliationSelection = if (next in GRADES) copy(grade = next) else this

    /** 範囲外の位置は無視し、無効な所属を作らない。 */
    fun withClassIndex(index: Int): NittcAffiliationSelection = when {
        index !in classOptions.indices -> this
        isFirstYear -> copy(firstYearClass = FIRST_YEAR_CLASSES.first + index)
        else -> copy(course = NittcCourse.entries[index])
    }

    companion object {
        val GRADES = 1..5
        val FIRST_YEAR_CLASSES = 1..4
        private val firstYearPattern = Regex("^1-([1-4])$")
        private val coursePattern = Regex("^([2-5])([MEIB])$")

        fun classOptionsFor(grade: Int): List<String> =
            if (grade == 1) FIRST_YEAR_CLASSES.map(Int::toString) else NittcCourse.entries.map { it.name }

        /** 保存済み所属から編集状態を作る。不正値は未選択として扱う。 */
        fun fromProfile(grade: Int?, classId: String?): NittcAffiliationSelection {
            val safeGrade = grade?.takeIf { it in GRADES } ?: 1
            val firstYear = classId?.let { firstYearPattern.matchEntire(it) }?.groupValues?.get(1)?.toInt()
            val course = classId?.let { coursePattern.matchEntire(it) }
                ?.takeIf { it.groupValues[1].toInt() == safeGrade }
                ?.let { NittcCourse.valueOf(it.groupValues[2]) }
            return NittcAffiliationSelection(
                grade = safeGrade,
                firstYearClass = firstYear.takeIf { safeGrade == 1 },
                course = course
            )
        }
    }
}

/**
 * ホイールのフリング終了位置を最寄りの項目へ丸める。
 * [position] と [projectedDistance] は項目単位で、範囲外は端へ寄せる。
 */
internal fun wheelSnapIndex(position: Float, projectedDistance: Float, count: Int): Int {
    if (count <= 0 || !position.isFinite()) return 0
    val target = (position + projectedDistance).takeIf { it.isFinite() } ?: position
    return target.roundToInt().coerceIn(0, count - 1)
}

/** スナップ開始時に引き継ぐ速度の上限（項目/秒）。 */
private const val WHEEL_MAX_SETTLE_VELOCITY = 8f

/**
 * フリング後のスナップへ引き継ぐ速度（項目/秒）。端の項目へさらに外向きへ進む勢いは
 * ばねの行き過ぎを大きくするだけなので捨て、それ以外も上限を設ける。
 */
internal fun wheelSettleVelocity(velocity: Float, target: Int, count: Int): Float {
    if (!velocity.isFinite() || count <= 0) return 0f
    val outward = (target <= 0 && velocity < 0f) || (target >= count - 1 && velocity > 0f)
    return if (outward) 0f else velocity.coerceIn(-WHEEL_MAX_SETTLE_VELOCITY, WHEEL_MAX_SETTLE_VELOCITY)
}
