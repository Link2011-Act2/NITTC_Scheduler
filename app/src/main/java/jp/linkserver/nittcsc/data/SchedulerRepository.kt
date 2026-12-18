package jp.linkserver.nittcsc.data

import jp.linkserver.nittcsc.logic.NittcAffiliationChange
import jp.linkserver.nittcsc.logic.NittcAffiliationPlanner
import jp.linkserver.nittcsc.logic.NittcAffiliationState
import jp.linkserver.nittcsc.logic.sameSubject
import jp.linkserver.nittcsc.logic.subjectIdentityKey
import jp.linkserver.nittcsc.logic.linkedLessonSubjectRename
import jp.linkserver.nittcsc.logic.isClearlyRelatedSubjectRename

import jp.linkserver.nittcsc.InternalFeatureFlags
import jp.linkserver.nittcsc.logic.CLASS_SLOTS
import jp.linkserver.nittcsc.logic.InitialSetupDraft
import jp.linkserver.nittcsc.logic.SetupConvenienceDraft
import jp.linkserver.nittcsc.logic.forTimetable
import jp.linkserver.nittcsc.logic.ExportRange
import jp.linkserver.nittcsc.logic.GeneratedLesson
import jp.linkserver.nittcsc.logic.LessonKey
import jp.linkserver.nittcsc.logic.PeriodLabelStyle
import jp.linkserver.nittcsc.logic.TimetableTerm
import jp.linkserver.nittcsc.logic.academicYearEnd
import jp.linkserver.nittcsc.logic.academicYearForDate
import jp.linkserver.nittcsc.logic.academicYearStart
import jp.linkserver.nittcsc.logic.applyChangedLesson
import jp.linkserver.nittcsc.logic.resolveTimetableSlot
import jp.linkserver.nittcsc.logic.firstSemesterRange
import jp.linkserver.nittcsc.logic.formatExamPeriodLabel
import jp.linkserver.nittcsc.logic.defaultDayType
import jp.linkserver.nittcsc.logic.duplicateLongBreaks
import jp.linkserver.nittcsc.logic.shouldAdvanceAcademicYear
import jp.linkserver.nittcsc.logic.timetableTermForDate
import jp.linkserver.nittcsc.sktjf.SktjfVisibleExtra
import jp.linkserver.nittcsc.sktjf.SktjfExtraLessonDraft
import jp.linkserver.nittcsc.sktjf.SktjfTimedSchedule
import jp.linkserver.nittcsc.sktjf.SktjfScheduleData
import jp.linkserver.nittcsc.sktjf.SktjfExtraLessonResolver
import jp.linkserver.nittcsc.sktjf.SktjfElectiveSchedule
import jp.linkserver.nittcsc.sktjf.SktjfCycle
import jp.linkserver.nittcsc.sktjf.editSktjfExtraLesson as editSktjfExtraLessonContent
import jp.linkserver.nittcsc.sktjf.installedSktjfSources
import jp.linkserver.nittcsc.sktjf.blockedSktjfApply
import jp.linkserver.nittcsc.sktjf.reconfirmedSchoolVacations
import androidx.room.withTransaction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.Month
import java.time.temporal.TemporalAdjusters

class SchedulerRepository(
    private val db: AppDatabase,
    private val uiDesignPreferences: UiDesignPreferences,
    private val attachmentContext: android.content.Context? = null
) {

    private val dao: SchedulerDao = db.schedulerDao()
    internal val attachmentStore = attachmentContext?.let(::AttachmentStore)

    internal fun verifyAttachmentFiles(refs: List<TaskAttachment>) {
        if (refs.isEmpty()) return
        val store = requireNotNull(attachmentStore)
        require(refs.all { ref -> store.file(ref).let { it.isFile && it.length() == ref.size } })
    }

    private val dataTransfer = SchedulerDataTransfer(this, db)

    companion object {
        private const val MAX_FUTURE_META_DRIFT_MS = 5 * 60 * 1000L
        const val DATASET_TASKS = "tasks"
        const val DATASET_PLANS = "plans"
        const val DATASET_LESSONS = "lessons"
        const val DATASET_DAY_TYPES = "dayTypes"
        const val DATASET_LONG_BREAKS = "longBreaks"
        const val DATASET_CANCELLED_LESSONS = "cancelledLessons"
        const val DATASET_CHANGED_LESSONS = "changedLessons"
        const val DATASET_LESSON_NOTES = "lessonNotes"
        const val DATASET_EXAM_TIMETABLES = "examTimetables"
        val SYNC_DATASET_KEYS = listOf(
            DATASET_TASKS,
            DATASET_PLANS,
            DATASET_LESSONS,
            DATASET_DAY_TYPES,
            DATASET_LONG_BREAKS,
            DATASET_CANCELLED_LESSONS,
            DATASET_CHANGED_LESSONS,
            DATASET_LESSON_NOTES,
            DATASET_EXAM_TIMETABLES
        )
    }

    val settingsFlow: Flow<SettingsEntity?> = dao.observeSettings()
    val uiDesignModeFlow: Flow<UiDesignMode> = uiDesignPreferences.uiDesignMode
    internal val schoolVacationsFlow = dao.observeSchoolVacations()
    val dayTypesFlow: Flow<List<DayTypeEntity>> = combine(
        dao.observeDayTypes(), schoolVacationsFlow, dao.observeUsageMode(), dao.observeLongBreaks()
    ) { days, vacations, mode, manual ->
        days.withSchoolVacations(if (mode?.mode == SchedulerUsageMode.NITTC.name) vacations else emptyList(), manual = manual)
    }
    val cancelledLessonsFlow: Flow<List<CancelledLessonEntity>> = dao.observeCancelledLessons()
    val changedLessonsFlow: Flow<List<ChangedLessonEntity>> = dao.observeChangedLessons()
    val lessonNotesFlow: Flow<List<LessonNoteEntity>> = dao.observeLessonNotes()
    val examDaySchedulesFlow: Flow<List<ExamDayScheduleEntity>> = dao.observeExamDaySchedules()
    val examLessonsFlow: Flow<List<ExamLessonEntity>> = dao.observeExamLessons()
    val lessonNotificationExclusionsFlow: Flow<List<LessonNotificationExclusionEntity>> = dao.observeLessonNotificationExclusions()
    val longBreaksFlow: Flow<List<LongBreakEntity>> = dao.observeLongBreaks()
    val lessonsFlow: Flow<List<LessonEntity>> = dao.observeLessons()
    val tasksFlow: Flow<List<TaskEntity>> = dao.observeTasks()
    val plansFlow: Flow<List<PlanEntity>> = dao.observePlans()
    val syncProfileFlow: Flow<SyncProfileEntity?> = dao.observeSyncProfile()
    val syncRegisteredDevicesFlow: Flow<List<SyncRegisteredDeviceEntity>> = dao.observeSyncRegisteredDevices()
    val usageModeFlow: Flow<UsageModeEntity?> = dao.observeUsageMode()
    val nittcProfilesFlow: Flow<List<NittcProfileEntity>> = dao.observeNittcProfiles()
    val nittcYearTransitionsFlow: Flow<List<NittcYearTransitionEntity>> = dao.observeNittcYearTransitions()
    val sktjfExtraLessonsFlow: Flow<List<SktjfExtraLessonEntity>> = dao.observeSktjfExtraLessons()
    val sktjfSelectionGroupsFlow: Flow<List<SktjfSelectionGroupEntity>> = dao.observeSktjfSelectionGroups()
    val sktjfSourceStatesFlow: Flow<List<SktjfSourceStateEntity>> = dao.observeSktjfSourceStates()

    suspend fun setUsageMode(mode: SchedulerUsageMode) = db.withTransaction {
        val previous = dao.getUsageMode()
        dao.upsertUsageMode(UsageModeEntity(mode = mode.name, migratedFromLegacy = previous?.migratedFromLegacy ?: false))
    }

    suspend fun saveNittcProfile(profile: NittcProfileEntity) {
        profile.validateProfile()
        dao.upsertNittcProfiles(listOf(profile))
    }

    internal suspend fun saveNittcConfiguration(expectedMode: UsageModeEntity?, expectedProfile: NittcProfileEntity?,
        mode: SchedulerUsageMode, profile: NittcProfileEntity?): Boolean {
        require((mode == SchedulerUsageMode.NITTC) == (profile != null))
        return saveNittcAffiliations(expectedMode, profile?.let { mapOf(it.academicYear to expectedProfile) } ?: emptyMap(),
            mode, listOfNotNull(profile))
    }

    /** 利用モードと複数年度の所属（現在・過去・来年度）をまとめて保存する。判定は [NittcAffiliationPlanner] に任せる。 */
    internal suspend fun saveNittcAffiliations(expectedMode: UsageModeEntity?, expectedProfiles: Map<Int, NittcProfileEntity?>,
        mode: SchedulerUsageMode, profiles: List<NittcProfileEntity>): Boolean = db.withTransaction {
        applyNittcAffiliationChange(NittcAffiliationPlanner.configuration(readNittcAffiliationState(), expectedMode, expectedProfiles, mode, profiles))
    }

    /** 移行時は利用モードと選んだ年度の所属だけを変更し、同じ選択の再試行は書き込まない。 */
    internal suspend fun saveSchoolMigration(expectedMode: UsageModeEntity?, expectedProfile: NittcProfileEntity?,
        mode: SchedulerUsageMode, profile: NittcProfileEntity?): Boolean = db.withTransaction {
        if (dao.getSettings()?.let { it.initialSetupCompleted && it.pendingLegacyTimetableYear == null } != true)
            return@withTransaction false
        require((mode == SchedulerUsageMode.NITTC) == (profile != null))
        val current = readNittcAffiliationState()
        val change = NittcAffiliationPlanner.configuration(current, expectedMode,
            profile?.let { mapOf(it.academicYear to expectedProfile) }.orEmpty(), mode, listOfNotNull(profile))
            ?: return@withTransaction false
        val changedProfile = profile != expectedProfile && profile != null
        applyNittcAffiliationChange(change.copy(
            mode = change.mode.takeUnless { it == current.mode },
            profiles = if (changedProfile) change.profiles else emptyList(),
            deletedTransitionYears = if (changedProfile) change.deletedTransitionYears else emptySet()
        ))
    }

    internal suspend fun recordNittcYearOutcome(year: Int, expectedMode: UsageModeEntity?, expectedProfile: NittcProfileEntity?,
        expectedTransition: NittcYearTransitionEntity?, outcome: NittcYearOutcome): Boolean = db.withTransaction {
        applyNittcAffiliationChange(NittcAffiliationPlanner.record(readNittcAffiliationState(), year, expectedMode, expectedProfile,
            expectedTransition, outcome))
    }

    internal suspend fun saveNittcYearAffiliation(year: Int, expectedMode: UsageModeEntity?, expectedProfile: NittcProfileEntity?,
        expectedTransition: NittcYearTransitionEntity?, expectedPrevious: NittcProfileEntity?, profile: NittcProfileEntity): Boolean = db.withTransaction {
        applyNittcAffiliationChange(NittcAffiliationPlanner.saveYearAffiliation(readNittcAffiliationState(), year, expectedMode, expectedProfile,
            expectedTransition, expectedPrevious, profile))
    }

    private suspend fun readNittcAffiliationState() =
        NittcAffiliationState(dao.getUsageMode(), dao.getNittcProfilesOnce(), dao.getNittcYearTransitions())

    /** トランザクション内で呼ぶ。競合して保存しない場合（null）は false。 */
    private suspend fun applyNittcAffiliationChange(change: NittcAffiliationChange?): Boolean {
        if (change == null) return false
        if (change.profiles.isNotEmpty()) dao.upsertNittcProfiles(change.profiles)
        change.deletedTransitionYears.forEach { dao.deleteNittcYearTransition(it) }
        if (change.transitions.isNotEmpty()) dao.upsertNittcYearTransitions(change.transitions)
        change.mode?.let { dao.upsertUsageMode(it) }
        return true
    }

    internal suspend fun previewSktjf(document: jp.linkserver.nittcsc.sktjf.SktjfDocument): jp.linkserver.nittcsc.sktjf.SktjfPreviewResult =
        jp.linkserver.nittcsc.sktjf.SktjfApplyCoordinator(db, this).preview(document)

    internal suspend fun previewTimedSktjf(candidate: jp.linkserver.nittcsc.sktjf.SktjfV2Candidate): jp.linkserver.nittcsc.sktjf.SktjfV2ApplyPreview? =
        jp.linkserver.nittcsc.sktjf.SktjfApplyCoordinator(db, this).previewV2(candidate)

    internal suspend fun previewSelectionSktjf(candidate: jp.linkserver.nittcsc.sktjf.SktjfV3Candidate,
        choices: Map<String,String?> = emptyMap()): jp.linkserver.nittcsc.sktjf.SktjfV2ApplyPreview? =
        jp.linkserver.nittcsc.sktjf.SktjfApplyCoordinator(db, this).previewV3(candidate, choices)

    internal suspend fun sktjfUpdateSnapshot(): jp.linkserver.nittcsc.sktjf.SktjfUpdateSnapshot = db.withTransaction {
        val mode = dao.getUsageMode()?.mode?.let { value -> SchedulerUsageMode.entries.firstOrNull { it.name == value } }
        jp.linkserver.nittcsc.sktjf.SktjfUpdateSnapshot(mode, dao.getNittcProfilesOnce(), dao.getSktjfSourceStates(), dao.getNittcYearTransitions())
    }

    internal suspend fun applySktjf(preview: jp.linkserver.nittcsc.sktjf.SktjfApplyPreview,
        lessons: Map<String, jp.linkserver.nittcsc.sktjf.SktjfConflictChoice>,
        days: Map<LocalDate, jp.linkserver.nittcsc.sktjf.SktjfConflictChoice>): jp.linkserver.nittcsc.sktjf.SktjfApplyResult =
        jp.linkserver.nittcsc.sktjf.SktjfApplyCoordinator(db, this).let { coordinator ->
            try {
                preview.timed?.let { coordinator.applyV2(it.copy(localFile = preview.localFile), lessons, days) }
                    ?: coordinator.apply(preview, lessons, days)
            } catch (error: Exception) {
                blockedSktjfApply("apply_transaction", error)
                throw error
            }
        }

    internal suspend fun selectSktjfCourse(expected: SktjfSelectionGroupEntity, selectedLessonId: String?): Boolean = db.withTransaction {
        val current = dao.getSktjfSelectionGroups().singleOrNull {
            it.academicYear == expected.academicYear && it.term == expected.term && it.classId == expected.classId && it.groupId == expected.groupId
        } ?: return@withTransaction false
        if (current != expected || dao.getUsageMode()?.mode != SchedulerUsageMode.NITTC.name) return@withTransaction false
        val profile = dao.getNittcProfilesOnce().singleOrNull { it.academicYear == current.academicYear }
            ?: return@withTransaction false
        val activeClass = installedSktjfSources(dao.getSktjfSourceStates())[current.academicYear to current.term]?.classId ?: profile.classId
        if (activeClass != current.classId) return@withTransaction false
        if (selectedLessonId != null) {
            val ids = org.json.JSONArray(current.lessonIdsJson)
            if ((0 until ids.length()).none { ids.getString(it) == selectedLessonId }) return@withTransaction false
            val matching = dao.getSktjfExtraLessons().filter { it.academicYear == current.academicYear && it.term == current.term &&
                it.classId == current.classId && it.sourceLessonId == selectedLessonId }
            val content = matching.singleOrNull()?.let { jp.linkserver.nittcsc.sktjf.SktjfBaselineCodec.decode(it.contentJson).lessons.lessons[it.id] }
                ?: return@withTransaction false
            if (!content.conditions.matches(profile.attributes())) return@withTransaction false
        }
        val updated = current.copy(selectedLessonId = selectedLessonId)
        if (runCatching { SktjfSelectionGroupBackup.validate(updated) }.isFailure) return@withTransaction false
        if (updated != current) {
            dao.upsertSktjfSelectionGroups(listOf(updated))
            val term = if (current.term == "S") TimetableTerm.FIRST else TimetableTerm.SECOND
            touchSyncDatasetMeta(LessonSyncPartition(current.academicYear, term).datasetKey)
        }
        true
    }

    internal suspend fun editSktjfExtraLesson(expected: SktjfVisibleExtra, draft: SktjfExtraLessonDraft): Boolean = db.withTransaction {
        val current = dao.getSktjfExtraLesson(expected.id) ?: return@withTransaction false
        val profile = dao.getNittcProfilesOnce().singleOrNull { it.academicYear == current.academicYear } ?: return@withTransaction false
        val activeClass = installedSktjfSources(dao.getSktjfSourceStates())[current.academicYear to current.term]?.classId ?: profile.classId
        if (dao.getUsageMode()?.mode != SchedulerUsageMode.NITTC.name ||
            activeClass != current.classId ||
            current.contentJson != expected.storedContentJson || current.sourceLessonId != expected.sourceLessonId) return@withTransaction false
        if (!runCatching { profile.validateProfile(); expected.content.conditions.matches(profile.attributes()) }.getOrDefault(false)) return@withTransaction false
        val updated = editSktjfExtraLessonContent(current, draft)
        if (updated == current) return@withTransaction true
        dao.upsertSktjfExtraLessons(listOf(updated))
        val before = expected.content.subject
        val after = draft.subject.trim()
        if (before != after && after.isNotEmpty() &&
            (draft.followDifferentSubject || isClearlyRelatedSubjectRename(before, after))) {
            val now = System.currentTimeMillis()
            val tasks = dao.getTasksOnce().filter { it.extraLessonId == current.id && sameSubject(it.subject, before) }
                .map { it.copy(subject = after, updatedAt = now) }
            val plans = dao.getPlansOnce().filter { it.extraLessonId == current.id && sameSubject(it.subject, before) }
                .map { it.copy(subject = after, updatedAt = now) }
            if (tasks.isNotEmpty()) { dao.upsertTasks(tasks); touchSyncDatasetMeta(DATASET_TASKS) }
            if (plans.isNotEmpty()) { dao.upsertPlans(plans); touchSyncDatasetMeta(DATASET_PLANS) }
        }
        val term = if (current.term == "S") TimetableTerm.FIRST else TimetableTerm.SECOND
        touchSyncDatasetMeta(LessonSyncPartition(current.academicYear, term).datasetKey)
        true
    }

    suspend fun initialize(today: LocalDate = LocalDate.now()) {
        db.withTransaction {
            val stored = dao.getSettings()
            var settings = stored ?: defaultSettings(today)
            val normalizedActiveYear = settings.activeAcademicYear.takeIf { it > 0 }
                ?: academicYearForDate(settings.termStart)
            if (normalizedActiveYear != settings.activeAcademicYear) {
                settings = settings.copy(activeAcademicYear = normalizedActiveYear)
            }
            if (shouldAdvanceAcademicYear(settings.activeAcademicYear, today)) {
                val academicYear = academicYearForDate(today)
                settings = settings.copy(
                    activeAcademicYear = academicYear,
                    termStart = academicYearStart(academicYear),
                    termEnd = academicYearEnd(academicYear)
                )
                touchSyncDatasetMeta(DATASET_DAY_TYPES)
            }
            if (
                !InternalFeatureFlags.NATURAL_LANGUAGE_TASK_ADD &&
                settings.enableNaturalLanguageTaskAdd
            ) {
                settings = settings.copy(enableNaturalLanguageTaskAdd = false)
            }
            if (!InternalFeatureFlags.INITIAL_SETUP && !settings.initialSetupCompleted) {
                settings = settings.copy(initialSetupCompleted = true)
            }
            // 切り替えを隠している版では有効に戻す。入力済みのB授業・試験時間割は消さない。
            if (!InternalFeatureFlags.SPECIAL_TIMETABLE_TOGGLES &&
                (!settings.enableAbTimetable || !settings.enableExamTimetable)
            ) {
                settings = settings.copy(enableAbTimetable = true, enableExamTimetable = true)
            }
            if (settings != stored) dao.upsertSettings(settings)
            if (ensureLessonRows(settings.activeAcademicYear, TimetableTerm.entries.toSet(), settings.periodsPerDay)) {
                touchSyncDatasetMeta(
                    *TimetableTerm.entries.map {
                        LessonSyncPartition(settings.activeAcademicYear, it).datasetKey
                    }.toTypedArray()
                )
            }
            syncDayTypes(settings)
        }
    }

    suspend fun refreshAcademicYear(today: LocalDate = LocalDate.now()): Boolean =
        db.withTransaction {
            var settings = dao.getSettings()
            if (settings == null) {
                settings = defaultSettings(today)
                dao.upsertSettings(settings)
            }
            val normalizedActiveYear = settings.activeAcademicYear.takeIf { it > 0 }
                ?: academicYearForDate(settings.termStart)
            if (normalizedActiveYear != settings.activeAcademicYear) {
                settings = settings.copy(activeAcademicYear = normalizedActiveYear)
                dao.upsertSettings(settings)
            }
            val advanced = shouldAdvanceAcademicYear(settings.activeAcademicYear, today)
            if (advanced) {
                val academicYear = academicYearForDate(today)
                settings = settings.copy(
                    activeAcademicYear = academicYear,
                    termStart = academicYearStart(academicYear),
                    termEnd = academicYearEnd(academicYear)
                )
                dao.upsertSettings(settings)
            }
            val rowsChanged = ensureLessonRows(
                settings.activeAcademicYear,
                TimetableTerm.entries.toSet(),
                settings.periodsPerDay
            )
            syncDayTypes(settings)
            if (advanced || rowsChanged) {
                touchSyncDatasetMeta(DATASET_DAY_TYPES)
                if (rowsChanged) touchSyncDatasetMeta(
                    *TimetableTerm.entries.map {
                        LessonSyncPartition(settings.activeAcademicYear, it).datasetKey
                    }.toTypedArray()
                )
            }
            advanced
        }

    suspend fun hasPendingLegacyTimetableSelection(): Boolean =
        dao.getSettings()?.pendingLegacyTimetableYear != null

    suspend fun assignLegacyTimetableTo(term: TimetableTerm): Boolean = db.withTransaction {
        val settings = dao.getSettings() ?: return@withTransaction false
        val academicYear = settings.pendingLegacyTimetableYear ?: return@withTransaction false
        if (term == TimetableTerm.SECOND) {
            val secondTerm = dao.getLessonsOnce().filter {
                it.academicYear == academicYear && it.timetableTerm == TimetableTerm.SECOND
            }
            // 新しい学期に入力済みの授業がある場合は上書きしない。
            if (secondTerm.any { it.hasEnteredLessonContent() }) return@withTransaction false
            dao.deleteLessonsForPartition(academicYear, TimetableTerm.SECOND)
            // 行の ID を保持し、既存の課題・予定との関連付けを維持する。
            dao.moveFirstTermLessonsToSecond(academicYear)
        }

        ensureLessonRows(academicYear, TimetableTerm.entries.toSet(), settings.periodsPerDay)
        dao.upsertSettings(settings.copy(pendingLegacyTimetableYear = null))
        touchSyncDatasetMeta(
            LessonSyncPartition(academicYear, TimetableTerm.FIRST).datasetKey,
            LessonSyncPartition(academicYear, TimetableTerm.SECOND).datasetKey
        )
        true
    }

    private fun LessonEntity.hasEnteredLessonContent(): Boolean =
        mode != LessonMode.WEEKLY ||
            weeklySubject.isNotBlank() || weeklyTeacher.isNotBlank() || !weeklyLocation.isNullOrBlank() ||
            aSubject.isNotBlank() || aTeacher.isNotBlank() || !aLocation.isNullOrBlank() ||
            bSubject.isNotBlank() || bTeacher.isNotBlank() || !bLocation.isNullOrBlank()

    suspend fun prepareNextAcademicYear(today: LocalDate = LocalDate.now()): Boolean {
        refreshAcademicYear(today)
        return db.withTransaction {
            var settings = dao.getSettings() ?: return@withTransaction false
            if (settings.activeAcademicYear <= 0) {
                settings = settings.copy(
                    activeAcademicYear = academicYearForDate(settings.termStart)
                )
                dao.upsertSettings(settings)
            }
            val targetAcademicYear = settings.activeAcademicYear + 1
            val rowsChanged = ensureLessonRows(
                targetAcademicYear,
                setOf(TimetableTerm.FIRST),
                settings.periodsPerDay
            )
            syncDayTypes(settings)
            if (rowsChanged) {
                touchSyncDatasetMeta(
                    LessonSyncPartition(targetAcademicYear, TimetableTerm.FIRST).datasetKey,
                    DATASET_DAY_TYPES
                )
            }
            rowsChanged
        }
    }

    suspend fun updateTerm(startDate: LocalDate, endDate: LocalDate): Boolean {
        return db.withTransaction {
            var current = dao.getSettings() ?: defaultSettings(LocalDate.now())
            val normalizedStart = minOf(startDate, endDate)
            val normalizedEnd = maxOf(startDate, endDate)
            val activeAcademicYear = current.activeAcademicYear.takeIf { it > 0 }
                ?: academicYearForDate(current.termStart)
            if (
                normalizedStart.isBefore(academicYearStart(activeAcademicYear)) ||
                normalizedEnd.isAfter(academicYearEnd(activeAcademicYear))
            ) {
                return@withTransaction false
            }
            if (current.activeAcademicYear != activeAcademicYear) {
                current = current.copy(activeAcademicYear = activeAcademicYear)
            }
            dao.upsertSettings(
                current.copy(
                    termStart = normalizedStart,
                    termEnd = normalizedEnd
                )
            )
            syncDayTypes()
            touchSyncDatasetMeta(DATASET_DAY_TYPES)
            true
        }
    }

    suspend fun updateScheduleSettings(
        periodsPerDay: Int,
        periodDurationMin: Int,
        breakBetweenPeriodsMin: Int,
        lunchBreakMin: Int,
        lunchAfterPeriod: Int,
        firstPeriodStartHour: Int,
        firstPeriodStartMinute: Int,
        periodLabelStyle: PeriodLabelStyle,
        arrivalHour: Int,
        arrivalMinute: Int,
        departureHour: Int,
        departureMinute: Int
    ) {
        db.withTransaction {
            val current = dao.getSettings() ?: return@withTransaction
            dao.upsertSettings(
                current.copy(
                    periodsPerDay = periodsPerDay,
                    periodDurationMin = periodDurationMin,
                    breakBetweenPeriodsMin = breakBetweenPeriodsMin,
                    lunchBreakMin = lunchBreakMin,
                    lunchAfterPeriod = lunchAfterPeriod,
                    firstPeriodStartHour = firstPeriodStartHour,
                    firstPeriodStartMinute = firstPeriodStartMinute,
                    useKosenMode = periodLabelStyle == PeriodLabelStyle.PAIR_KOSHI,
                    periodLabelStyle = periodLabelStyle,
                    arrivalHour = arrivalHour,
                    arrivalMinute = arrivalMinute,
                    arrivalTimeAuto = arrivalHour < 0,
                    departureHour = departureHour,
                    departureMinute = departureMinute
                )
            )
            ensureLessonRows()
            touchSyncDatasetMeta(DATASET_LESSONS)
        }
    }

    /** 汎用モードの初期設定。利用モードと時間設定を同じトランザクションで確定する。 */
    suspend fun completeInitialSetup(draft: InitialSetupDraft) {
        db.withTransaction {
            val current = requireNotNull(dao.getSettings())
            check(!current.initialSetupCompleted)
            dao.upsertSettings(draft.applyTo(current))
            dao.upsertUsageMode(UsageModeEntity(mode = SchedulerUsageMode.GENERIC.name,
                migratedFromLegacy = dao.getUsageMode()?.migratedFromLegacy ?: false))
            ensureLessonRows()
            syncDayTypes()
            touchSyncDatasetMeta(DATASET_LESSONS, DATASET_DAY_TYPES)
        }
    }

    /**
     * 鶴岡高専モードの初期設定で、所属と学校標準設定を保存する。
     * 配信の適用前に必要なため、初期設定自体は未完了のまま残す。
     */
    internal suspend fun saveInitialNittcSetup(profile: NittcProfileEntity): Boolean = db.withTransaction {
        profile.validateProfile()
        val current = dao.getSettings() ?: return@withTransaction false
        if (current.initialSetupCompleted) return@withTransaction false
        dao.upsertSettings(InitialSetupDraft.tsuruoka().applyTo(current, complete = false))
        dao.upsertNittcProfiles(listOf(profile))
        if (dao.getNittcYearTransition(profile.academicYear)?.outcome == NittcYearOutcome.DEFERRED.name)
            dao.deleteNittcYearTransition(profile.academicYear)
        dao.upsertUsageMode(UsageModeEntity(mode = SchedulerUsageMode.NITTC.name,
            migratedFromLegacy = dao.getUsageMode()?.migratedFromLegacy ?: false))
        ensureLessonRows()
        syncDayTypes()
        touchSyncDatasetMeta(DATASET_LESSONS, DATASET_DAY_TYPES)
        true
    }

    /** 利用モードが確定している場合だけ初期設定を完了にする。 */
    internal suspend fun finishInitialSetup(convenience: SetupConvenienceDraft): Boolean = db.withTransaction {
        val current = dao.getSettings() ?: return@withTransaction false
        if (current.initialSetupCompleted) return@withTransaction true
        if (dao.getUsageMode()?.mode == null) return@withTransaction false
        dao.upsertSettings(convenience.applyTo(current).copy(initialSetupCompleted = true))
        true
    }

    suspend fun toggleAbTimetable(enabled: Boolean) {
        db.withTransaction {
            val current = dao.getSettings() ?: return@withTransaction
            dao.upsertSettings(current.copy(enableAbTimetable = enabled))
        }
    }

    suspend fun toggleExamTimetable(enabled: Boolean) {
        db.withTransaction {
            val current = dao.getSettings() ?: return@withTransaction
            dao.upsertSettings(current.copy(enableExamTimetable = enabled))
        }
    }

    suspend fun toggleSemesterTimetables(enabled: Boolean) {
        db.withTransaction {
            val current = dao.getSettings() ?: return@withTransaction
            dao.upsertSettings(current.copy(enableSemesterTimetables = enabled))
            ensureLessonRows()
        }
    }

    suspend fun updateSecondTermStart(month: Int, day: Int) {
        require(jp.linkserver.nittcsc.logic.validSecondTermStart(month, day))
        db.withTransaction {
            val current = dao.getSettings() ?: return@withTransaction
            dao.upsertSettings(current.copy(secondTermStartMonth = month, secondTermStartDay = day))
            syncDayTypes()
            touchSyncDatasetMeta(DATASET_DAY_TYPES)
        }
    }

    suspend fun toggleLocalAi(enabled: Boolean) {
        val current = dao.getSettings() ?: return
        dao.upsertSettings(current.copy(enableLocalAi = enabled))
    }

    suspend fun toggleNaturalLanguageTaskAdd(enabled: Boolean) {
        val current = dao.getSettings() ?: return
        dao.upsertSettings(
            current.copy(
                enableNaturalLanguageTaskAdd =
                    enabled && InternalFeatureFlags.NATURAL_LANGUAGE_TASK_ADD
            )
        )
    }

    suspend fun updateExamTimetableSettings(
        periodsPerDay: Int,
        periodDurationMin: Int,
        breakBetweenPeriodsMin: Int,
        lunchBreakMin: Int,
        lunchAfterPeriod: Int,
        firstPeriodStartHour: Int,
        firstPeriodStartMinute: Int,
        arrivalHour: Int,
        arrivalMinute: Int
    ) {
        val current = dao.getSettings() ?: return
        val normalizedPeriods = periodsPerDay.coerceIn(1, 12)
        dao.upsertSettings(
            current.copy(
                examPeriodsPerDay = normalizedPeriods,
                examPeriodDurationMin = periodDurationMin.coerceIn(10, 180),
                examBreakBetweenPeriodsMin = breakBetweenPeriodsMin.coerceIn(0, 120),
                examLunchBreakMin = lunchBreakMin.coerceIn(0, 180),
                examLunchAfterPeriod = lunchAfterPeriod.coerceIn(0, normalizedPeriods),
                examFirstPeriodStartHour = firstPeriodStartHour.coerceIn(0, 23),
                examFirstPeriodStartMinute = firstPeriodStartMinute.coerceIn(0, 59),
                examArrivalHour = arrivalHour.coerceIn(0, 23),
                examArrivalMinute = arrivalMinute.coerceIn(0, 59)
            )
        )
    }

    suspend fun saveExamDaySchedule(
        schedule: ExamDayScheduleEntity,
        lessons: List<ExamLessonEntity>
    ) {
        db.withTransaction {
            dao.upsertExamDaySchedule(schedule)
            dao.deleteExamLessonsForDate(schedule.date)
            val normalizedLessons = lessons
                .filter { it.date == schedule.date }
                .sortedBy { it.slotIndex }
            if (normalizedLessons.isNotEmpty()) {
                dao.upsertExamLessons(normalizedLessons)
            }
            touchSyncDatasetMeta(DATASET_EXAM_TIMETABLES)
        }
    }

    suspend fun saveExamPeriodSchedules(
        schedules: List<ExamDayScheduleEntity>,
        lessons: List<ExamLessonEntity>,
        expectedSchedules: Map<LocalDate, ExamDayScheduleEntity>? = null,
        expectedLessons: Map<Pair<LocalDate, Int>, ExamLessonEntity>? = null
    ): Boolean {
        if (schedules.isEmpty()) return false
        return db.withTransaction {
            val dates = schedules.map { it.date }.toSet()
            if (dates.size != schedules.size || lessons.any { it.date !in dates }) return@withTransaction false
            if (expectedSchedules != null && dao.getExamDaySchedulesOnce().filter { it.date in dates }.associateBy { it.date } !=
                expectedSchedules.filterKeys { it in dates }) return@withTransaction false
            if (expectedLessons != null && dao.getExamLessonsOnce().filter { it.date in dates }.associateBy { it.date to it.slotIndex } !=
                expectedLessons.filterKeys { it.first in dates }) return@withTransaction false
            val slots = lessons.groupBy { it.date }
            if (!schedules.all { schedule ->
                val rows = slots[schedule.date].orEmpty()
                rows.isNotEmpty() && rows.distinctBy { it.slotIndex }.size == rows.size
            }) return@withTransaction false
            schedules.forEach { schedule ->
                dao.upsertExamDaySchedule(schedule)
            }
            // 空欄への変更も行として保存し、編集中に追加された別のコマは残す。
            val targetDates = schedules.map { it.date }.toSet()
            val normalizedLessons = lessons
                .filter { it.date in targetDates }
                .sortedWith(compareBy<ExamLessonEntity> { it.date }.thenBy { it.slotIndex })
            if (normalizedLessons.isNotEmpty()) {
                dao.upsertExamLessons(normalizedLessons)
            }
            touchSyncDatasetMeta(DATASET_EXAM_TIMETABLES)
            true
        }
    }

    suspend fun updateExamLessonMemo(date: LocalDate, slotIndex: Int, text: String) {
        db.withTransaction {
            val lesson = dao.getExamLesson(date, slotIndex) ?: return@withTransaction
            val normalizedText = text.trim()
            if (lesson.memo == normalizedText) return@withTransaction
            dao.upsertExamLessons(
                listOf(
                    lesson.copy(
                        memo = normalizedText,
                        updatedAt = System.currentTimeMillis()
                    )
                )
            )
            touchSyncDatasetMeta(DATASET_EXAM_TIMETABLES)
        }
    }

    suspend fun deleteExamDaySchedule(date: LocalDate) {
        db.withTransaction {
            dao.deleteExamLessonsForDate(date)
            dao.deleteExamDaySchedule(date)
            touchSyncDatasetMeta(DATASET_EXAM_TIMETABLES)
        }
    }

    suspend fun toggleDrawerNavigation(enabled: Boolean) {
        val current = dao.getSettings() ?: return
        dao.upsertSettings(current.copy(useDrawerNavigation = enabled))
    }

    suspend fun toggleShowSyncButton(enabled: Boolean) {
        val current = dao.getSettings() ?: return
        dao.upsertSettings(current.copy(showSyncButton = enabled))
    }

    suspend fun updateUiDesignMode(mode: UiDesignMode) {
        uiDesignPreferences.setUiDesignMode(mode)
    }

    suspend fun toggleAddTasksToCalendar(enabled: Boolean) {
        val current = dao.getSettings() ?: return
        dao.upsertSettings(current.copy(addTasksToCalendar = enabled))
    }

    suspend fun toggleSyncLessonsToCalendar(enabled: Boolean) {
        val current = dao.getSettings() ?: return
        dao.upsertSettings(current.copy(syncLessonsToCalendar = enabled))
    }

    suspend fun enableSyncLessonsToCalendar(start: LocalDate, end: LocalDate) {
        val current = dao.getSettings() ?: return
        val normalizedStart = minOf(start, end)
        val normalizedEnd = maxOf(start, end)
        dao.upsertSettings(
            current.copy(
                syncLessonsToCalendar = true,
                lessonCalendarSyncStart = normalizedStart,
                lessonCalendarSyncEnd = normalizedEnd
            )
        )
    }

    suspend fun updateLessonCalendarSyncRange(start: LocalDate, end: LocalDate) {
        val current = dao.getSettings() ?: return
        val normalizedStart = minOf(start, end)
        val normalizedEnd = maxOf(start, end)
        dao.upsertSettings(
            current.copy(
                lessonCalendarSyncStart = normalizedStart,
                lessonCalendarSyncEnd = normalizedEnd
            )
        )
    }

    suspend fun toggleCurrentTimeMarker(enabled: Boolean) {
        val current = dao.getSettings() ?: return
        dao.upsertSettings(current.copy(showCurrentTimeMarker = enabled))
    }

    suspend fun toggleUnifyTaskPlanView(enabled: Boolean) {
        val current = dao.getSettings() ?: return
        dao.upsertSettings(current.copy(unifyTaskPlanView = enabled))
    }

    suspend fun toggleShowWeekdayOnDates(enabled: Boolean) {
        val current = dao.getSettings() ?: return
        dao.upsertSettings(current.copy(showWeekdayOnDates = enabled))
    }

    suspend fun toggleAdvancedTimeSettingsUi(enabled: Boolean) {
        val current = dao.getSettings() ?: return
        dao.upsertSettings(current.copy(useAdvancedTimeSettingsUi = enabled))
    }

    suspend fun toggleLessonStartNotifications(enabled: Boolean) {
        val current = dao.getSettings() ?: return
        dao.upsertSettings(current.copy(lessonStartNotificationEnabled = enabled))
    }

    suspend fun updateLessonStartNotificationMinutesBefore(minutesBefore: Int) {
        val current = dao.getSettings() ?: return
        dao.upsertSettings(
            current.copy(
                lessonStartNotificationMinutesBefore = minutesBefore.coerceIn(0, 360)
            )
        )
    }

    suspend fun toggleLessonStartNotificationLiveUpdates(enabled: Boolean) {
        val current = dao.getSettings() ?: return
        dao.upsertSettings(current.copy(lessonStartNotificationLiveUpdatesEnabled = enabled))
    }

    suspend fun toggleLessonStartNotificationProgressCountsDown(enabled: Boolean) {
        val current = dao.getSettings() ?: return
        dao.upsertSettings(current.copy(lessonStartNotificationProgressCountsDown = enabled))
    }

    suspend fun updateLessonStartNotificationLiveUpdateEarlyMinutes(minutes: Int) {
        val current = dao.getSettings() ?: return
        dao.upsertSettings(
            current.copy(
                lessonStartNotificationLiveUpdateEarlyMinutes = minutes.coerceIn(0, 5)
            )
        )
    }

    suspend fun updateLessonStartNotificationChipMode(mode: LessonStartNotificationChipMode) {
        val current = dao.getSettings() ?: return
        dao.upsertSettings(current.copy(lessonStartNotificationChipMode = mode))
    }

    suspend fun upsertLessonNotificationExclusion(
        subject: String,
        teacher: String?,
        matchTeacher: Boolean
    ) {
        val normalizedSubject = subject.trim()
        if (normalizedSubject.isBlank()) return
        dao.upsertLessonNotificationExclusion(
            LessonNotificationExclusionEntity(
                subject = normalizedSubject,
                teacher = teacher?.trim()?.takeIf { it.isNotEmpty() },
                matchTeacher = matchTeacher && !teacher.isNullOrBlank()
            )
        )
    }

    suspend fun deleteLessonNotificationExclusion(exclusionId: Long) {
        dao.deleteLessonNotificationExclusion(exclusionId)
    }

    suspend fun updateHfToken(token: String?) {
        val current = dao.getSettings() ?: return
        dao.upsertSettings(current.copy(hfToken = token))
    }

    suspend fun toggleDayType(date: LocalDate) {
        db.withTransaction {
            val existing = dao.getDayType(date)
            val current = existing?.dayType ?: DayType.A
            val next = when (current) {
                DayType.A -> DayType.B
                DayType.B -> DayType.HOLIDAY
                DayType.HOLIDAY -> DayType.A
            }
            dao.upsertDayType(
                DayTypeEntity(
                    date = date,
                    dayType = next,
                    overrideLessonDayOfWeek = existing?.overrideLessonDayOfWeek,
                    overrideLessonDayType = existing?.overrideLessonDayType,
                    holidaySpecialLabel = if (next == DayType.HOLIDAY) existing?.holidaySpecialLabel else null,
                    schoolEventName = existing?.schoolEventName, schoolEventKind = existing?.schoolEventKind
                )
            )
            touchSyncDatasetMeta(DATASET_DAY_TYPES)
        }
    }

    suspend fun upsertDayType(date: LocalDate, dayType: DayType) {
        db.withTransaction {
            val existing = dao.getDayType(date)
            dao.upsertDayType(
                DayTypeEntity(
                    date = date,
                    dayType = dayType,
                    overrideLessonDayOfWeek = existing?.overrideLessonDayOfWeek,
                    overrideLessonDayType = existing?.overrideLessonDayType,
                    holidaySpecialLabel = if (dayType == DayType.HOLIDAY) existing?.holidaySpecialLabel else null,
                    schoolEventName = existing?.schoolEventName, schoolEventKind = existing?.schoolEventKind
                )
            )
            touchSyncDatasetMeta(DATASET_DAY_TYPES)
        }
    }

    suspend fun upsertDayTypes(dates: List<LocalDate>, dayType: DayType) {
        db.withTransaction {
            val existing = dao.getDayTypesOnce().associateBy { it.date }
            val entities = dates.distinct().map { date ->
                DayTypeEntity(
                    date = date,
                    dayType = dayType,
                    overrideLessonDayOfWeek = existing[date]?.overrideLessonDayOfWeek,
                    overrideLessonDayType = existing[date]?.overrideLessonDayType,
                    holidaySpecialLabel = if (dayType == DayType.HOLIDAY) existing[date]?.holidaySpecialLabel else null,
                    schoolEventName = existing[date]?.schoolEventName, schoolEventKind = existing[date]?.schoolEventKind
                )
            }
            if (entities.isNotEmpty()) {
                dao.upsertDayTypes(entities)
                touchSyncDatasetMeta(DATASET_DAY_TYPES)
            }
        }
    }

    suspend fun upsertLessonOverride(date: LocalDate, dayOfWeek: Int, dayType: DayType) {
        db.withTransaction {
            val existing = dao.getDayType(date)
            val currentDayType = existing?.dayType ?: defaultDayType(date)
            val shouldClearOverride = dayOfWeek == date.dayOfWeek.value && dayType == currentDayType

            dao.upsertDayType(
                if (shouldClearOverride) {
                    DayTypeEntity(
                        date = date,
                        dayType = currentDayType,
                        overrideLessonDayOfWeek = null,
                        overrideLessonDayType = null,
                        holidaySpecialLabel = if (currentDayType == DayType.HOLIDAY) existing?.holidaySpecialLabel else null,
                        schoolEventName = existing?.schoolEventName, schoolEventKind = existing?.schoolEventKind
                    )
                } else {
                    DayTypeEntity(
                        date = date,
                        dayType = dayType,
                        overrideLessonDayOfWeek = dayOfWeek,
                        overrideLessonDayType = dayType,
                        holidaySpecialLabel = if (dayType == DayType.HOLIDAY) existing?.holidaySpecialLabel else null,
                        schoolEventName = existing?.schoolEventName, schoolEventKind = existing?.schoolEventKind
                    )
                }
            )
            touchSyncDatasetMeta(DATASET_DAY_TYPES)
        }
    }

    suspend fun updateHolidaySpecialLabel(date: LocalDate, label: HolidaySpecialLabel?) {
        db.withTransaction {
            val existing = dao.getDayType(date)
            if (existing == null && label == null) return@withTransaction
            dao.upsertDayType(
                if (label == null) {
                    requireNotNull(existing).copy(holidaySpecialLabel = null)
                } else {
                    (existing ?: DayTypeEntity(date = date, dayType = DayType.HOLIDAY)).copy(
                        dayType = DayType.HOLIDAY,
                        overrideLessonDayOfWeek = null,
                        overrideLessonDayType = null,
                        holidaySpecialLabel = label
                    )
                }
            )
            touchSyncDatasetMeta(DATASET_DAY_TYPES)
        }
    }

    suspend fun clearLessonOverride(date: LocalDate) {
        db.withTransaction {
            val existing = dao.getDayType(date) ?: return@withTransaction
            dao.upsertDayType(
                existing.copy(
                    overrideLessonDayOfWeek = null,
                    overrideLessonDayType = null
                )
            )
            touchSyncDatasetMeta(DATASET_DAY_TYPES)
        }
    }

    suspend fun setLessonCancelled(date: LocalDate, slotIndex: Int, cancelled: Boolean) {
        db.withTransaction {
            if (cancelled) {
                dao.upsertCancelledLesson(CancelledLessonEntity(date = date, slotIndex = slotIndex))
            } else {
                dao.deleteCancelledLesson(date, slotIndex)
            }
            touchSyncDatasetMeta(DATASET_CANCELLED_LESSONS)
        }
    }

    suspend fun upsertChangedLesson(
        date: LocalDate,
        slotIndex: Int,
        subject: String,
        teacher: String,
        location: String?
    ) {
        db.withTransaction {
            dao.upsertChangedLesson(
                ChangedLessonEntity(
                    date = date,
                    slotIndex = slotIndex,
                    subject = subject.trim(),
                    teacher = teacher.trim(),
                    location = location?.trim()?.takeIf { it.isNotEmpty() }
                )
            )
            touchSyncDatasetMeta(DATASET_CHANGED_LESSONS)
        }
    }

    suspend fun deleteChangedLesson(date: LocalDate, slotIndex: Int) {
        db.withTransaction {
            dao.deleteChangedLesson(date, slotIndex)
            touchSyncDatasetMeta(DATASET_CHANGED_LESSONS)
        }
    }

    suspend fun upsertLessonNote(date: LocalDate, slotIndex: Int, text: String) {
        val trimmed = text.trim()
        db.withTransaction {
            if (trimmed.isBlank()) {
                dao.deleteLessonNote(date, slotIndex)
            } else {
                dao.upsertLessonNote(
                    LessonNoteEntity(
                        date = date,
                        slotIndex = slotIndex,
                        text = trimmed,
                        updatedAt = System.currentTimeMillis()
                    )
                )
            }
            touchSyncDatasetMeta(DATASET_LESSON_NOTES)
        }
    }

    suspend fun deleteLessonNote(date: LocalDate, slotIndex: Int) {
        db.withTransaction {
            dao.deleteLessonNote(date, slotIndex)
            touchSyncDatasetMeta(DATASET_LESSON_NOTES)
        }
    }

    suspend fun upsertLongBreak(
        id: Long?, name: String, startDate: LocalDate, endDate: LocalDate, expected: LongBreakEntity? = null
    ): Boolean = db.withTransaction {
        if (id != null) {
            val stored = dao.getLongBreak(id) ?: return@withTransaction false
            if (expected != null && expected != stored) return@withTransaction false
        }
        dao.upsertLongBreak(LongBreakEntity(id ?: 0, name, minOf(startDate, endDate), maxOf(startDate, endDate)))
        touchSyncDatasetMeta(DATASET_LONG_BREAKS)
        true
    }

    suspend fun deleteLongBreak(longBreak: LongBreakEntity): Boolean = db.withTransaction {
        if (dao.getLongBreak(longBreak.id) != longBreak) return@withTransaction false
        dao.deleteLongBreak(longBreak)
        touchSyncDatasetMeta(DATASET_LONG_BREAKS)
        true
    }

    suspend fun upsertLesson(
        academicYear: Int,
        timetableTerm: TimetableTerm,
        dayOfWeek: Int,
        slotIndex: Int,
        draft: LessonDraft,
        followDifferentSubject: Boolean = false,
        renameFrom: LessonEntity? = null
    ) {
        db.withTransaction {
            val existing = dao.getLesson(academicYear, timetableTerm, dayOfWeek, slotIndex)
            // A/B無効時の通常入力はA側を編集し、非表示のB側は保持する。
            if (dao.getSettings()?.enableAbTimetable == false &&
                existing?.mode == LessonMode.ALTERNATING && draft.mode == LessonMode.WEEKLY
            ) {
                dao.upsertLesson(existing.copy(
                    aSubject = draft.weeklySubject.trim(), aTeacher = draft.weeklyTeacher.trim(),
                    aLocation = draft.weeklyLocation.trim().takeIf { it.isNotEmpty() }
                ))
                followLinkedLessonSubjectChanges(existing, LessonDraft(mode = LessonMode.ALTERNATING,
                    aSubject = draft.weeklySubject, bSubject = existing.bSubject), followDifferentSubject)
                touchSyncDatasetMeta(LessonSyncPartition(academicYear, timetableTerm).datasetKey)
                return@withTransaction
            }
            val weeklySubject = draft.weeklySubject.trim()
            val weeklyTeacher = draft.weeklyTeacher.trim()
            val weeklyLocation = draft.weeklyLocation.trim().takeIf { it.isNotEmpty() }
            val aSubject = draft.aSubject.trim()
            val aTeacher = draft.aTeacher.trim()
            val aLocation = draft.aLocation.trim().takeIf { it.isNotEmpty() }
            val bSubject = draft.bSubject.trim()
            val bTeacher = draft.bTeacher.trim()
            val bLocation = draft.bLocation.trim().takeIf { it.isNotEmpty() }
            dao.upsertLesson(
                LessonEntity(
                    id = existing?.id ?: 0,
                    academicYear = academicYear,
                    timetableTerm = timetableTerm,
                    dayOfWeek = dayOfWeek,
                    slotIndex = slotIndex,
                    mode = draft.mode,
                    weeklySubject = if (draft.mode == LessonMode.WEEKLY) weeklySubject else "",
                    weeklyTeacher = if (draft.mode == LessonMode.WEEKLY) weeklyTeacher else "",
                    weeklyLocation = if (draft.mode == LessonMode.WEEKLY) weeklyLocation else null,
                    aSubject = if (draft.mode == LessonMode.ALTERNATING) aSubject else "",
                    aTeacher = if (draft.mode == LessonMode.ALTERNATING) aTeacher else "",
                    aLocation = if (draft.mode == LessonMode.ALTERNATING) aLocation else null,
                    bSubject = if (draft.mode == LessonMode.ALTERNATING) bSubject else "",
                    bTeacher = if (draft.mode == LessonMode.ALTERNATING) bTeacher else "",
                    bLocation = if (draft.mode == LessonMode.ALTERNATING) bLocation else null,
                    inactiveModeDraftsJson = existing?.inactiveModeDraftsJson ?: "[]"
                )
            )
            val original = renameFrom?.takeIf { existing != null && it.id == existing.id && it.lessonKey() == existing.lessonKey() }
            if (existing != null) followLinkedLessonSubjectChanges(existing, draft, followDifferentSubject)
            if (original != null && original != existing) followLinkedLessonSubjectChanges(original, draft, followDifferentSubject)
            touchSyncDatasetMeta(LessonSyncPartition(academicYear, timetableTerm).datasetKey)
        }
    }

    private suspend fun followLinkedLessonSubjectChanges(existing: LessonEntity, draft: LessonDraft, followDifferentSubject: Boolean) {
        fun target(subject: String): String? {
            val (before, after) = linkedLessonSubjectRename(existing, draft, subject) ?: return null
            return after.takeIf { followDifferentSubject || isClearlyRelatedSubjectRename(before, after) }
        }
        val now = System.currentTimeMillis()
        val tasks = dao.getTasksByLessonId(existing.id).mapNotNull { task ->
            if (task.extraLessonId != null) null else target(task.subject)?.let { task.copy(subject = it, updatedAt = now) }
        }
        val plans = dao.getPlansByLessonId(existing.id).mapNotNull { plan ->
            if (plan.extraLessonId != null) null else target(plan.subject)?.let { plan.copy(subject = it, updatedAt = now) }
        }
        if (tasks.isNotEmpty()) { dao.upsertTasks(tasks); touchSyncDatasetMeta(DATASET_TASKS) }
        if (plans.isNotEmpty()) { dao.upsertPlans(plans); touchSyncDatasetMeta(DATASET_PLANS) }
    }

    internal suspend fun schoolCalendarRevision(year: Int, term: String) = dao.getSchoolCalendarRevision(year, term)

    internal suspend fun recordCalendarComparison(document: jp.linkserver.nittcsc.sktjf.SktjfDocument, previous: String) =
        dao.recordCalendarComparison(document.academicYear, document.term, document.classId, document.revision, previous)

    internal suspend fun applySchoolCalendar(document: jp.linkserver.nittcsc.sktjf.SktjfDocument) =
        db.withTransaction {
            dao.storeOfficialCalendar(document, updateBaseline = true) { touchSyncDatasetMeta(DATASET_DAY_TYPES) }
        }

    internal suspend fun applySchoolVacations(revision: String, periods: List<jp.linkserver.nittcsc.sktjf.SktjfVacation>) =
        db.withTransaction {
            if (dao.getUsageMode()?.mode != SchedulerUsageMode.NITTC.name) return@withTransaction false
            val existing = dao.getSchoolVacations()
            val updates = jp.linkserver.nittcsc.sktjf.updatedSchoolVacations(revision, periods, existing)
            val obsolete = jp.linkserver.nittcsc.sktjf.supersededSpringIds(updates, existing)
            if (obsolete.isNotEmpty()) dao.deleteSchoolVacations(obsolete)
            if (updates.isNotEmpty()) dao.upsertSchoolVacations(updates)

            val official = updates + reconfirmedSchoolVacations(revision, periods, existing)
            if (official.isEmpty()) return@withTransaction false
            val duplicates = duplicateLongBreaks(dao.getLongBreaksOnce(), official)
            if (duplicates.isNotEmpty()) {
                duplicates.forEach { dao.deleteLongBreak(it) }
                touchSyncDatasetMeta(DATASET_LONG_BREAKS)
            }
            updates.isNotEmpty() || duplicates.isNotEmpty()
        }

    internal suspend fun editSchoolVacation(expected: SchoolVacationEntity, local: SchoolVacationPeriod?): Boolean =
        db.withTransaction {
            if (dao.getSchoolVacations().none { it == expected }) return@withTransaction false
            if (local != null && !local.isValid()) return@withTransaction false
            dao.upsertSchoolVacations(listOf(expected.copy(local = local)))
            true
        }

    suspend fun syncDayTypes() = db.withTransaction {
        syncDayTypes(dao.getSettings() ?: return@withTransaction)
    }

    private suspend fun syncDayTypes(settings: SettingsEntity) {
        val activeAcademicYear = settings.activeAcademicYear.takeIf { it > 0 }
            ?: academicYearForDate(settings.termStart)
        val preparedNextAcademicYear = (activeAcademicYear + 1).takeIf { academicYear ->
            dao.countLessons(academicYear, TimetableTerm.FIRST) > 0
        }
        val ranges = buildList {
            add(settings.termStart..settings.termEnd)
            preparedNextAcademicYear?.let {
                add(firstSemesterRange(it, settings.secondTermStartMonth, settings.secondTermStartDay))
            }
        }

        val existing = dao.getDayTypesInRange(
            ranges.minOf { it.start }, ranges.maxOf { maxOf(it.start, it.endInclusive) }
        ).associateBy { it.date }
        val rebuilt = mutableListOf<DayTypeEntity>()
        for (date in ranges.flatMap { range -> range.start.toDateRange(range.endInclusive) }.distinct()) {
            if (date in existing) continue
            rebuilt += DayTypeEntity(date, defaultDayType(date))
        }

        if (rebuilt.isNotEmpty()) dao.upsertDayTypes(rebuilt)
    }

    suspend fun generateLessons(range: ExportRange, today: LocalDate = LocalDate.now()): List<GeneratedLesson> {
        syncDayTypes()

        val settings = dao.getSettings() ?: return emptyList()
        val dateBounds = when (range) {
            is ExportRange.Custom -> range.start..range.end
            is ExportRange.ThisWeek -> {
                // 週表示でも過去日は含めない:
                // 平日: 今日〜今週金曜 / 土日: 次週月曜〜次週金曜
                val startDate = when (today.dayOfWeek) {
                    DayOfWeek.SATURDAY, DayOfWeek.SUNDAY -> today.with(TemporalAdjusters.next(DayOfWeek.MONDAY))
                    else -> today
                }
                val weekStart = startDate.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                val weekEnd = weekStart.plusDays(4)
                maxOf(startDate, settings.termStart)..minOf(weekEnd, settings.termEnd)
            }
        }

        if (dateBounds.start > dateBounds.endInclusive) return emptyList()

        val start = dateBounds.start
        val end = dateBounds.endInclusive
        val mode = dao.getUsageMode()?.mode?.let { value -> SchedulerUsageMode.entries.firstOrNull { it.name == value } }
        val data = SktjfScheduleData.load(dao, mode)
        val storedLessons = dao.getLessonsOnce()
        val extraResolver = SktjfExtraLessonResolver.create(mode, data)
        val electiveSchedule = SktjfElectiveSchedule.create(mode, data)
        val timedSchedule = SktjfTimedSchedule.create(mode, data, storedLessons)
        val dayTypeMap = dao.getEffectiveDayTypesInRange(data.vacations, start, end)
            .associateBy { it.date }
        val lessons = storedLessons.map { it.forTimetable(settings.enableAbTimetable) }
            .associateBy { it.lessonKey() }
        val cancelledLessons = dao.getCancelledLessonsInRange(start, end)
            .mapTo(mutableSetOf()) { it.date to it.slotIndex }
        val examLessonsByDate = if (settings.enableExamTimetable) {
            dao.getExamLessonsInRange(start, end).groupBy { it.date }
        } else emptyMap()
        val examScheduleDates = if (examLessonsByDate.isEmpty()) emptySet() else {
            dao.getExamDaySchedulesInRange(start, end).mapNotNullTo(mutableSetOf()) { schedule ->
                schedule.date.takeIf { date ->
                    examLessonsByDate[date].orEmpty().any { it.hasEnteredContent() } &&
                        dayTypeMap[date]?.holidaySpecialLabel?.usesExamTimetable == true
                }
            }
        }

        val slots = settings.basicClassSlots()
        val changedLessons = dao.getChangedLessonsInRange(start, end)
            .associateBy { it.date to it.slotIndex }
        val regular = buildList {
            for (date in start.toDateRange(end)) {
                if (date in examScheduleDates) {
                    examLessonsByDate[date].orEmpty()
                        .sortedBy { it.slotIndex }
                        .filter { it.subject.isNotBlank() }
                        .forEach { exam ->
                            add(
                                GeneratedLesson(
                                    date = date,
                                    slot = jp.linkserver.nittcsc.logic.ClassSlot(
                                        index = exam.slotIndex,
                                        label = formatExamPeriodLabel(
                                            exam.slotIndex,
                                            settings.periodLabelStyle
                                        ),
                                        start = LocalTime.of(exam.startHour, exam.startMinute),
                                        end = LocalTime.of(exam.endHour, exam.endMinute)
                                    ),
                                    subject = exam.subject,
                                    teacher = exam.teacher,
                                    location = exam.location.takeIf { it.isNotBlank() }
                                )
                            )
                        }
                    continue
                }
                val dayTypeEntity = dayTypeMap[date]
                val dayType = dayTypeEntity?.dayType ?: defaultDayType(date)
                if (dayType == DayType.HOLIDAY) continue

                val dayKey = dayTypeEntity?.overrideLessonDayOfWeek ?: date.dayOfWeek.value
                val lessonDayType = dayTypeEntity?.overrideLessonDayType ?: dayType
                val year = academicYearForDate(date)
                val timetableTerm = timetableTermForDate(
                    date, settings.enableSemesterTimetables, settings.secondTermStartMonth, settings.secondTermStartDay
                )
                for (slot in slots) {
                    if ((date to slot.index) in cancelledLessons) continue
                    val key = LessonKey(year, timetableTerm, dayKey, slot.index)
                    val base = resolveTimetableSlot(date, key, lessonDayType, lessons[key], timedSchedule, electiveSchedule)
                    val resolved = applyChangedLesson(base, changedLessons[date to slot.index]) ?: continue
                    if (resolved.subject.isBlank()) continue

                    add(
                        GeneratedLesson(
                            date = date,
                            slot = slot,
                            subject = resolved.subject,
                            teacher = resolved.teacher,
                            location = resolved.location,
                            extraLessonId = resolved.extraLessonId
                        )
                    )
                }
            }
        }
        if (extraResolver.isEmpty()) return regular
        val extras = jp.linkserver.nittcsc.sktjf.additionalCalendarLessons(dateBounds, settings, slots,
            dayTypeMap, cancelledLessons, examScheduleDates, extraResolver).filterNot { item ->
            val day = dayTypeMap[item.date]
            val effective = day?.overrideLessonDayOfWeek ?: item.date.dayOfWeek.value
            val cycle = if ((day?.overrideLessonDayType ?: day?.dayType) == DayType.B) SktjfCycle.B else SktjfCycle.A
            val term = timetableTermForDate(item.date, settings.enableSemesterTimetables, settings.secondTermStartMonth, settings.secondTermStartDay)
            timedSchedule.manages(academicYearForDate(item.date), term, effective, item.slot.index + 1, cycle)
        }
        if (extras.isEmpty()) return regular
        return (regular + extras).sortedWith(compareBy({ it.date }, { it.slot.index }, { it.extraLessonId ?: "" }))
    }

    internal suspend fun ensureLessonRows() {
        val settings = dao.getSettings() ?: return
        val activeAcademicYear = settings.activeAcademicYear.takeIf { it > 0 }
            ?: academicYearForDate(settings.termStart)
        ensureLessonRows(activeAcademicYear, TimetableTerm.entries.toSet(), settings.periodsPerDay)
    }

    private suspend fun ensureLessonRows(
        academicYear: Int,
        timetableTerms: Set<TimetableTerm>,
        periodsPerDay: Int
    ): Boolean {
        val existing = dao.getLessonKeys(academicYear).toHashSet()
        var changed = false
        for (timetableTerm in timetableTerms) {
            for (day in 1..5) {
                for (slot in 0 until periodsPerDay) {
                    val key = LessonKey(academicYear, timetableTerm, day, slot)
                    if (key !in existing) {
                        dao.upsertLesson(
                            LessonEntity(
                                academicYear = academicYear,
                                timetableTerm = timetableTerm,
                                dayOfWeek = day,
                                slotIndex = slot,
                                mode = LessonMode.WEEKLY,
                                weeklySubject = "",
                                weeklyTeacher = "",
                                weeklyLocation = null,
                                aSubject = "",
                                aTeacher = "",
                                aLocation = null,
                                bSubject = "",
                                bTeacher = "",
                                bLocation = null
                            )
                        )
                        changed = true
                    }
                }
            }
        }
        return changed
    }

    private fun defaultSettings(today: LocalDate): SettingsEntity {
        val fiscalStartYear = if (today.month.value >= Month.APRIL.value) today.year else today.year - 1
        return SettingsEntity(
            id = 1,
            termStart = LocalDate.of(fiscalStartYear, Month.APRIL, 1),
            termEnd = LocalDate.of(fiscalStartYear + 1, Month.MARCH, 31),
            activeAcademicYear = fiscalStartYear,
            initialSetupCompleted = !InternalFeatureFlags.INITIAL_SETUP,
            showCurrentTimeMarker = true,
            showWeekdayOnDates = true,
            arrivalHour = 8,
            arrivalMinute = 30
        )
    }

    internal fun clampFutureMetaTimestamp(value: Long, now: Long): Long {
        return value.coerceAtMost(now + MAX_FUTURE_META_DRIFT_MS)
    }

    internal suspend fun touchSyncDatasetMeta(vararg datasetKeys: String) {
        if (datasetKeys.isEmpty()) return
        val now = System.currentTimeMillis()
        for (key in recordDatasets) if (key in datasetKeys) dao.trackRecordChanges(key, now)
        val existingByKey = dao.getAllSyncDatasetMeta().associateBy { it.datasetKey }
        val expandedKeys = datasetKeys.flatMap { key ->
            if (key == DATASET_LESSONS) {
                dao.getLessonsOnce().map { lesson ->
                    LessonSyncPartition(lesson.academicYear, lesson.timetableTerm).datasetKey
                }.distinct()
            } else listOf(key)
        }
        dao.upsertSyncDatasetMetaList(
            expandedKeys.distinct().map { key ->
                val previous = existingByKey[key]?.lastUpdatedAt ?: 0L
                SyncDatasetMetaEntity(
                    datasetKey = key,
                    lastUpdatedAt = clampFutureMetaTimestamp(maxOf(now, previous + 1L), now),
                    lastUpdatedByDeviceId = ""
                )
            }
        )
    }

    // Task管理メソッド

    suspend fun saveAttachments(id: Long, isPlan: Boolean, attachments: List<TaskAttachment>) {
        db.withTransaction {
            // 編集中に変更された完了状態や期限を上書きせず、削除済みの項目も再作成しない。
            if (isPlan) {
                upsertPlan(checkNotNull(dao.getPlanById(id)).copy(attachments = attachments))
            } else {
                upsertTask(checkNotNull(dao.getTaskById(id)).copy(attachments = attachments))
            }
        }
    }

    suspend fun upsertTask(task: TaskEntity): TaskEntity {
        return db.withTransaction {
            verifyAttachmentFiles(task.attachments)
            val persistedTask = task.copy(updatedAt = System.currentTimeMillis())
            val rowId = dao.upsertTask(persistedTask)
            touchSyncDatasetMeta(DATASET_TASKS)
            if (persistedTask.id == 0L && rowId > 0L) {
                persistedTask.copy(id = rowId)
            } else {
                persistedTask
            }
        }
    }

    suspend fun upsertTasks(tasks: List<TaskEntity>) {
        if (tasks.isEmpty()) return
        db.withTransaction {
            val now = System.currentTimeMillis()
            tasks.forEach { verifyAttachmentFiles(it.attachments) }
            dao.upsertTasks(tasks.map { it.copy(updatedAt = now) })
            touchSyncDatasetMeta(DATASET_TASKS)
        }
    }

    internal suspend fun saveTaskCalendarIds(row: TaskEntity): TaskEntity? = db.withTransaction {
        if (dao.updateTaskCalendarIds(row.id, row.calendarEventId, row.reminderCalendarEventId) == 0) null
        else dao.getTaskById(row.id)
    }

    suspend fun getTaskById(id: Long): TaskEntity? {
        return dao.getTaskById(id)
    }

    suspend fun getTasksByDate(date: LocalDate): List<TaskEntity> {
        return dao.getTasksByDate(date)
    }

    suspend fun getTasksInRange(fromDate: LocalDate, toDate: LocalDate): List<TaskEntity> {
        return dao.getTasksInRange(fromDate, toDate)
    }

    suspend fun getIncompleteTasksOnce(): List<TaskEntity> {
        return dao.getIncompleteTasksOnce()
    }

    suspend fun getTasksByLessonId(lessonId: Long): List<TaskEntity> {
        return dao.getTasksByLessonId(lessonId)
    }

    suspend fun deleteTask(taskId: Long) {
        db.withTransaction {
            dao.deleteTask(taskId)
            touchSyncDatasetMeta(DATASET_TASKS)
        }
    }

    suspend fun deleteTasksByLessonId(lessonId: Long) {
        db.withTransaction {
            dao.deleteTasksByLessonId(lessonId)
            touchSyncDatasetMeta(DATASET_TASKS)
        }
    }

    suspend fun markTaskAsComplete(taskId: Long, completedDate: LocalDate = LocalDate.now()) {
        db.withTransaction {
            val task = dao.getTaskById(taskId) ?: return@withTransaction
            dao.upsertTask(task.copy(isCompleted = true, completedDate = completedDate, updatedAt = System.currentTimeMillis()))
            touchSyncDatasetMeta(DATASET_TASKS)
        }
    }

    suspend fun markTaskAsIncomplete(taskId: Long) {
        db.withTransaction {
            val task = dao.getTaskById(taskId) ?: return@withTransaction
            dao.upsertTask(task.copy(isCompleted = false, completedDate = null, updatedAt = System.currentTimeMillis()))
            touchSyncDatasetMeta(DATASET_TASKS)
        }
    }

    // Plan管理メソッド

    suspend fun upsertPlan(plan: PlanEntity): PlanEntity {
        return db.withTransaction {
            verifyAttachmentFiles(plan.attachments)
            val persistedPlan = plan.copy(updatedAt = System.currentTimeMillis())
            val rowId = dao.upsertPlan(persistedPlan)
            touchSyncDatasetMeta(DATASET_PLANS)
            if (persistedPlan.id == 0L && rowId > 0L) {
                persistedPlan.copy(id = rowId)
            } else {
                persistedPlan
            }
        }
    }

    suspend fun upsertPlans(plans: List<PlanEntity>) {
        if (plans.isEmpty()) return
        db.withTransaction {
            val now = System.currentTimeMillis()
            plans.forEach { verifyAttachmentFiles(it.attachments) }
            dao.upsertPlans(plans.map { it.copy(updatedAt = now) })
            touchSyncDatasetMeta(DATASET_PLANS)
        }
    }

    internal suspend fun savePlanCalendarIds(row: PlanEntity): PlanEntity? = db.withTransaction {
        if (dao.updatePlanCalendarIds(row.id, row.calendarEventId, row.reminderCalendarEventId) == 0) null
        else dao.getPlanById(row.id)
    }

    suspend fun getPlanById(id: Long): PlanEntity? {
        return dao.getPlanById(id)
    }

    suspend fun getPlansByDate(date: LocalDate): List<PlanEntity> {
        return dao.getPlansByDate(date)
    }

    suspend fun getPlansInRange(fromDate: LocalDate, toDate: LocalDate): List<PlanEntity> {
        return dao.getPlansInRange(fromDate, toDate)
    }

    suspend fun getIncompletePlansOnce(): List<PlanEntity> {
        return dao.getIncompletePlansOnce()
    }

    suspend fun getPlansByLessonId(lessonId: Long): List<PlanEntity> {
        return dao.getPlansByLessonId(lessonId)
    }

    suspend fun deletePlan(planId: Long) {
        db.withTransaction {
            dao.deletePlan(planId)
            touchSyncDatasetMeta(DATASET_PLANS)
        }
    }

    suspend fun deletePlansByLessonId(lessonId: Long) {
        db.withTransaction {
            dao.deletePlansByLessonId(lessonId)
            touchSyncDatasetMeta(DATASET_PLANS)
        }
    }

    suspend fun markPlanAsComplete(planId: Long, completedDate: LocalDate = LocalDate.now()) {
        db.withTransaction {
            val plan = dao.getPlanById(planId) ?: return@withTransaction
            dao.upsertPlan(plan.copy(isCompleted = true, completedDate = completedDate, updatedAt = System.currentTimeMillis()))
            touchSyncDatasetMeta(DATASET_PLANS)
        }
    }

    suspend fun markPlanAsIncomplete(planId: Long) {
        db.withTransaction {
            val plan = dao.getPlanById(planId) ?: return@withTransaction
            dao.upsertPlan(plan.copy(isCompleted = false, completedDate = null, updatedAt = System.currentTimeMillis()))
            touchSyncDatasetMeta(DATASET_PLANS)
        }
    }

    /**
     * 学科と教師を条件に、fromDate 以降の最初のレッスン日を検索
     * @param subject 検索対象の学科
     * @param teacher 検索対象の教師（useTeacherMatchingがtrueの場合のみ使用）
     * @param useTeacherMatching true: 学科と教師の両方で検索、false: 学科のみで検索
     * @param fromDate 検索開始日（デフォルト: 今日）
     * @return マッチするレッスン日、見つからない場合はnull
     */
    suspend fun calculateNextLessonDate(
        subject: String,
        teacher: String?,
        useTeacherMatching: Boolean,
        fromDate: LocalDate = LocalDate.now()
    ): LocalDate? {
        return calculateNextLessonDateTime(subject, teacher, useTeacherMatching, fromDate)?.first
    }

    suspend fun calculateNextLessonDateTime(
        subject: String,
        teacher: String?,
        useTeacherMatching: Boolean,
        fromDate: LocalDate = LocalDate.now(),
        fromTime: LocalTime = LocalTime.now()
    ): Pair<LocalDate, LocalTime>? {
        val settings = dao.getSettings() ?: return null
        return findLessonDateTime(subject, teacher.takeIf { useTeacherMatching }, settings,
            fromDate, maxOf(fromDate, settings.termEnd)) { date, time -> date != fromDate || time >= fromTime }
    }

    suspend fun calculatePreviousLessonDateTime(
        subject: String,
        teacher: String?,
        useTeacherMatching: Boolean,
        fromDate: LocalDate = LocalDate.now(),
        currentTime: LocalTime = LocalTime.now()
    ): Pair<LocalDate, LocalTime>? {
        val settings = dao.getSettings() ?: return null
        return findLessonDateTime(subject, teacher.takeIf { useTeacherMatching }, settings,
            settings.termStart, fromDate, reverse = true) { date, time -> date != fromDate || time < currentTime }
    }

    suspend fun calculateNextLessonDateTimeSkipCurrent(
        subject: String,
        teacher: String?,
        useTeacherMatching: Boolean,
        fromDate: LocalDate = LocalDate.now(),
        currentTime: LocalTime = LocalTime.now()
    ): Pair<LocalDate, LocalTime>? {
        val settings = dao.getSettings() ?: return null
        // 当日の次の時限を優先し、翌日からは期間末までを調べる。
        return findLessonDateTime(subject, teacher.takeIf { useTeacherMatching }, settings,
            fromDate, maxOf(fromDate.plusDays(1), settings.termEnd)) { date, time -> date != fromDate || time > currentTime }
    }

    private suspend fun findLessonDateTime(
        subject: String,
        teacher: String?,
        settings: SettingsEntity,
        start: LocalDate,
        end: LocalDate,
        reverse: Boolean = false,
        include: (LocalDate, LocalTime) -> Boolean
    ): Pair<LocalDate, LocalTime>? = withContext(Dispatchers.Default) {
        if (end < start || subject.isBlank()) return@withContext null
        val subjectKey = subjectIdentityKey(subject)
        val teacherName = teacher?.trim().orEmpty()
        val stored = dao.getLessonsForYears(academicYearForDate(start), academicYearForDate(end))
        val rows = stored.associate { it.lessonKey() to it.forTimetable(settings.enableAbTimetable) }
        val mode = dao.getUsageMode()?.mode?.let { value -> SchedulerUsageMode.entries.firstOrNull { it.name == value } }
        val data = SktjfScheduleData.load(dao, mode)
        val changed = dao.getChangedLessonsInRange(start, end).associateBy { it.date to it.slotIndex }
        val hasSubject = rows.values.any { row ->
            when (row.mode) {
                LessonMode.WEEKLY -> subjectIdentityKey(row.weeklySubject) == subjectKey
                LessonMode.ALTERNATING -> subjectIdentityKey(row.aSubject) == subjectKey ||
                    subjectIdentityKey(row.bSubject) == subjectKey
            }
        }
        if (!hasSubject && data.extras.isEmpty() && changed.values.none { subjectIdentityKey(it.subject) == subjectKey }) return@withContext null

        val slots = settings.basicClassSlots().let { if (reverse) it.asReversed() else it }
        val cancelled = dao.getCancelledLessonsInRange(start, end).mapTo(hashSetOf()) { it.date to it.slotIndex }
        val timed = SktjfTimedSchedule.create(mode, data, stored)
        val electives = SktjfElectiveSchedule.create(mode, data)
        // 直近の1週間で見つかれば、残りの学期の日付行は読み込まない。
        val windows = when {
            end.toEpochDay() - start.toEpochDay() < 7 -> listOf(start to end)
            reverse -> listOf(end.minusDays(6) to end, start to end.minusDays(7))
            else -> listOf(start to start.plusDays(6), start.plusDays(7) to end)
        }
        var subjectMatch: Pair<LocalDate, LocalTime>? = null
        for ((from, to) in windows) {
            val byDate = dao.getEffectiveDayTypesInRange(data.vacations, from, to).associateBy { it.date }
            val dates = if (reverse) generateSequence(to) { it.minusDays(1) }.takeWhile { it >= from }
                else from.toDateRange(to)
            for (date in dates) {
                ensureActive()
                val day = byDate[date]
                if ((day?.dayType ?: defaultDayType(date)) == DayType.HOLIDAY) continue
                val weekday = day?.overrideLessonDayOfWeek ?: date.dayOfWeek.value
                val type = day?.overrideLessonDayType ?: day?.dayType ?: DayType.A
                val year = academicYearForDate(date)
                val term = timetableTermForDate(date, settings.enableSemesterTimetables,
                    settings.secondTermStartMonth, settings.secondTermStartDay)
                for (slot in slots) {
                    val key = date to slot.index
                    if (!include(date, slot.start) || key in cancelled) continue
                    val lessonKey = LessonKey(year, term, weekday, slot.index)
                    val base = resolveTimetableSlot(date, lessonKey, type, rows[lessonKey], timed, electives)
                    val resolved = applyChangedLesson(base, changed[key]) ?: continue
                    if (subjectIdentityKey(resolved.subject) != subjectKey) continue
                    val match = date to slot.start
                    if (teacherName.isEmpty() || teacherMatchesSearch(resolved.teacher, teacherName)) return@withContext match
                    if (subjectMatch == null) subjectMatch = match
                }
            }
        }
        subjectMatch
    }

    private fun teacherMatchesSearch(teacher: String, normalizedTeacher: String): Boolean {
        val resolvedTeacher = teacher.trim()
        if (resolvedTeacher.equals(normalizedTeacher, ignoreCase = true)) return true

        val resolvedTeacherCandidates = resolvedTeacher
            .replace('，', '、')
            .replace(',', '、')
            .replace('　', ' ')
            .split('、', ' ')
            .map { it.trim() }
            .filter { it.isNotBlank() }

        return resolvedTeacherCandidates.any { it.equals(normalizedTeacher, ignoreCase = true) }
    }

    internal suspend fun collectUnusedAttachments() = attachmentStore?.collectGarbage(db)

    internal fun backup() = SchedulerBackup(db, dataTransfer, requireNotNull(attachmentStore))

    suspend fun exportAllData(): String = dataTransfer.exportAllData()

    suspend fun exportQrShare(selection: QrShareSelection): QrSharePayload =
        QrShareTransfer(this, db).export(selection)

    suspend fun importQrShare(payload: QrSharePayload, approvedNoteReplacements: Set<LessonNoteEntity> = emptySet()): QrShareImportedData =
        QrShareTransfer(this, db).import(payload, approvedNoteReplacements)

    internal suspend fun registeredPeer(deviceId: String) = dao.getSyncRegisteredDevice(deviceId)

    suspend fun exportSyncPayload(): org.json.JSONObject = dataTransfer.exportSyncPayload()

    private class ValidationComplete : RuntimeException()

    // ファイル受信後、両端末で実際の適用処理をロールバックして参照や制約を先に確認する。
    internal suspend fun validateSyncPayload(payload: org.json.JSONObject, expected: org.json.JSONObject) {
        try {
            db.withTransaction {
                applyInTransaction(payload, expected, SyncCalendarChanges())
                throw ValidationComplete()
            }
        } catch (_: ValidationComplete) {
            // Roomのトランザクション外で捕捉して、外部カレンダーにも反映しない。
        }
    }

    private suspend fun applyInTransaction(payload: org.json.JSONObject, expected: org.json.JSONObject?, calendar: SyncCalendarChanges) {
        val current = expected?.let {
            val snapshot = dataTransfer.exportSyncPayload()
            if (!snapshot.ownerDigests(payload).matchesOwnerDigests(it)) throw StaleSyncSnapshot()
            snapshot
        }
        if (payload.has(RECORD_AGREEMENTS)) {
            dao.stageRecordBases(current ?: dataTransfer.exportSyncPayload(), payload)
        }
        dataTransfer.applySyncPayload(payload, current, calendar)
        if (payload.has(RECORD_AGREEMENTS)) {
            val result = dataTransfer.exportSyncPayload()
            // 欠損行や不正値を読み飛ばしたまま両端末が同じ内容を失うことを防ぐ。
            // 時間割は参照維持のため空きコマを補う場合があり、双方の実データを別途照合する。
            val proof = result.syncProof()
            val expectedProof = payload.syncProof()
            for (key in syncDatasetKeys(payload)) if (lessonSyncPartition(key) == null && payload.has(key)) {
                check(expectedProof.getString(key) == proof.getString(key))
            }
        }
    }

    private suspend fun markPeerSynced(deviceId: String, mergedPayload: org.json.JSONObject) {
        val existing = dao.getSyncRegisteredDevice(deviceId) ?: return
        val meta = mergedPayload.getJSONObject("metadata")
        val lessonPartitionTimes = runCatching {
            org.json.JSONObject(existing.lastLessonPartitionsSyncAt)
        }.getOrElse { org.json.JSONObject() }
        mergedPayload.lessonPartitionKeys().forEach { key ->
            lessonPartitionTimes.put(
                key,
                meta.optJSONObject(key)?.optLong("updatedAt", 0L) ?: 0L
            )
        }
        dao.upsertSyncRegisteredDevice(
            existing.copy(
                lastSeenAt = System.currentTimeMillis(),
                lastTasksSyncAt = meta.optJSONObject(SchedulerRepository.DATASET_TASKS)?.optLong("updatedAt", existing.lastTasksSyncAt) ?: existing.lastTasksSyncAt,
                lastPlansSyncAt = meta.optJSONObject(SchedulerRepository.DATASET_PLANS)?.optLong("updatedAt", existing.lastPlansSyncAt) ?: existing.lastPlansSyncAt,
                lastLessonsSyncAt = meta.optJSONObject(SchedulerRepository.DATASET_LESSONS)?.optLong("updatedAt", existing.lastLessonsSyncAt) ?: existing.lastLessonsSyncAt,
                lastLessonPartitionsSyncAt = lessonPartitionTimes.toString(),
                lastDayTypesSyncAt = meta.optJSONObject(SchedulerRepository.DATASET_DAY_TYPES)?.optLong("updatedAt", existing.lastDayTypesSyncAt) ?: existing.lastDayTypesSyncAt,
                lastLongBreaksSyncAt = meta.optJSONObject(SchedulerRepository.DATASET_LONG_BREAKS)?.optLong("updatedAt", existing.lastLongBreaksSyncAt) ?: existing.lastLongBreaksSyncAt,
                lastCancelledLessonsSyncAt = meta.optJSONObject(SchedulerRepository.DATASET_CANCELLED_LESSONS)?.optLong("updatedAt", existing.lastCancelledLessonsSyncAt) ?: existing.lastCancelledLessonsSyncAt,
                lastChangedLessonsSyncAt = meta.optJSONObject(SchedulerRepository.DATASET_CHANGED_LESSONS)?.optLong("updatedAt", existing.lastChangedLessonsSyncAt) ?: existing.lastChangedLessonsSyncAt,
                lastLessonNotesSyncAt = meta.optJSONObject(SchedulerRepository.DATASET_LESSON_NOTES)?.optLong("updatedAt", existing.lastLessonNotesSyncAt) ?: existing.lastLessonNotesSyncAt,
                lastExamTimetablesSyncAt = meta.optJSONObject(SchedulerRepository.DATASET_EXAM_TIMETABLES)?.optLong("updatedAt", existing.lastExamTimetablesSyncAt) ?: existing.lastExamTimetablesSyncAt
            )
        )
    }

    internal suspend fun confirmSync(payload: org.json.JSONObject, proof: org.json.JSONObject, peerId: String? = null) {
        db.withTransaction {
            val actual = dataTransfer.exportSyncPayload()
            if (!actual.syncProof().matchesOwnerDigests(proof)) throw StaleSyncSnapshot()
            if (!peerId.isNullOrBlank()) markPeerSynced(peerId, payload)
            for (key in recordDatasets) {
                if (!payload.has(key)) continue
                val agreement = payload.agreement(key)
                val state = actual.recordState(key)
                val pending = state.optJSONObject("pending")
                val group = if (agreement != null) {
                    require(pending != null && pending.getString("goal") == proof.getString(key))
                    require(agreement.getString("group") == pending.getString("group"))
                    dao.clearRecordPending(key)
                    agreement.getString("group")
                } else {
                    require(pending == null)
                    val mode = payload.recordState(key).getString("mode")
                    if (mode == NATIVE || state.getString("mode") == mode) continue
                    require(state.getString("mode") == NATIVE)
                    java.util.UUID.fromString(mode).toString()
                }
                dao.upsertSyncDatasetMeta(SyncDatasetMetaEntity("record-base/$key", System.currentTimeMillis(), group))
                dao.upsertSyncDatasetMeta(SyncDatasetMetaEntity("record-origin/$key", state.getLong("generation") + 1, state.getString("origin")))
            }
        }
    }

    suspend fun applySyncPayload(payload: org.json.JSONObject, expectedOwners: org.json.JSONObject? = null) {
        val calendar = SyncCalendarChanges()
        db.withTransaction { applyInTransaction(payload, expectedOwners, calendar) }
        attachmentContext?.let { calendar.applyAfterCommit(it, this) }
    }

    suspend fun importAllData(json: String, requireSettings: Boolean = false) {
        dataTransfer.importAllData(json, requireSettings)
    }
}

private fun LocalDate.toDateRange(endDate: LocalDate): Sequence<LocalDate> {
    return generateSequence(this) { current ->
        current.plusDays(1).takeIf { !it.isAfter(endDate) }
    }
}
