package jp.linkserver.nittcsc.data

import androidx.room.withTransaction
import jp.linkserver.nittcsc.InternalFeatureFlags
import jp.linkserver.nittcsc.logic.PeriodLabelStyle
import jp.linkserver.nittcsc.logic.TimetableTerm
import jp.linkserver.nittcsc.logic.LessonKey
import jp.linkserver.nittcsc.logic.importedExamTimetableEnabled
import jp.linkserver.nittcsc.logic.academicYearForDate
import jp.linkserver.nittcsc.logic.parseSubmissionUrl
import java.time.DayOfWeek
import java.time.LocalDate

internal class SchedulerDataTransfer(
    private val repository: SchedulerRepository,
    private val db: AppDatabase
) {
    private val dao: SchedulerDao = db.schedulerDao()

    private fun org.json.JSONObject.submissionUrl(): String? =
        if (isNull("submissionUrl")) null else parseSubmissionUrl(get("submissionUrl"))

    private companion object {
        val EXTRA_LESSON_ID = Regex("^[A-Za-z0-9][A-Za-z0-9._-]{0,127}$")
        const val CURRENT_EXPORT_VERSION = 33
        const val MIN_SUPPORTED_IMPORT_VERSION = 1
        const val DATASET_TASKS = SchedulerRepository.DATASET_TASKS
        const val DATASET_PLANS = SchedulerRepository.DATASET_PLANS
        const val DATASET_LESSONS = SchedulerRepository.DATASET_LESSONS
        const val DATASET_DAY_TYPES = SchedulerRepository.DATASET_DAY_TYPES
        const val DATASET_LONG_BREAKS = SchedulerRepository.DATASET_LONG_BREAKS
        const val DATASET_CANCELLED_LESSONS = SchedulerRepository.DATASET_CANCELLED_LESSONS
        const val DATASET_CHANGED_LESSONS = SchedulerRepository.DATASET_CHANGED_LESSONS
        const val DATASET_LESSON_NOTES = SchedulerRepository.DATASET_LESSON_NOTES
        const val DATASET_EXAM_TIMETABLES = SchedulerRepository.DATASET_EXAM_TIMETABLES
        val SYNC_DATASET_KEYS = SchedulerRepository.SYNC_DATASET_KEYS
    }

    suspend fun exportAllData(): String = db.withTransaction {
        buildExportRoot(includeAttachments = false).toString(2)
    }

    // The caller keeps the snapshot and any attachment pins in the same transaction.
    suspend fun buildExportRoot(includeAttachments: Boolean): org.json.JSONObject {
        val settings = dao.getSettings()
        val lessons = dao.getLessonsOnce()
        val longBreaks = dao.getLongBreaksOnce()
        val dayTypes = dao.getDayTypesOnce()
        val tasks = dao.getTasksOnce()
        val plans = dao.getPlansOnce()
        require(includeAttachments || tasks.none { it.attachments.isNotEmpty() } && plans.none { it.attachments.isNotEmpty() }) {
            "添付ファイルを含むデータはこの形式で転送できません"
        }
        val lessonsById = lessons.associateBy { it.id }
        val cancelledLessons = dao.getCancelledLessonsOnce()
        val changedLessons = dao.getChangedLessonsOnce()
        val lessonNotes = dao.getLessonNotesOnce()
        val examDaySchedules = dao.getExamDaySchedulesOnce()
        val examLessons = dao.getExamLessonsOnce()
        val lessonNotificationExclusions = dao.getLessonNotificationExclusionsOnce()
        val modeProfileBackup = ModeProfileBackup(dao.getUsageMode(), dao.getNittcProfilesOnce())
        val sourceStates = dao.getSktjfSourceStates()
        val extraLessons = dao.getSktjfExtraLessons()
        val yearTransitions = dao.getNittcYearTransitions()

        val root = org.json.JSONObject()
        root.put("version", CURRENT_EXPORT_VERSION)
        root.put("exportedAt", LocalDate.now().toString())
        root.put("schema", "nittc-scheduler")
        root.put("nittcProfile", modeProfileBackup.encode())
        root.put("sktjfSourceState", SktjfSourceStateBackup.encode(sourceStates))
        root.put("sktjfExtraLessons", SktjfExtraLessonBackup.encode(extraLessons))
        root.put("sktjfSelectionGroups", SktjfSelectionGroupBackup.encode(dao.getSktjfSelectionGroups()))
        root.put("nittcYearTransitions", NittcYearTransitionBackup.encode(yearTransitions))
        root.put("schoolVacations", SchoolVacationBackup.encode(dao.getSchoolVacations()))

        if (settings != null) {
            root.put("settings", org.json.JSONObject().also { s ->
                s.put("termStart", settings.termStart.toString())
                s.put("termEnd", settings.termEnd.toString())
                s.put("activeAcademicYear", settings.activeAcademicYear)
                s.put("enableLocalAi", settings.enableLocalAi)
                s.put(
                    "enableNaturalLanguageTaskAdd",
                    settings.enableNaturalLanguageTaskAdd &&
                        InternalFeatureFlags.NATURAL_LANGUAGE_TASK_ADD
                )
                s.put("enableLessonNotes", true)
                s.put("hfToken", settings.hfToken)
                s.put("periodsPerDay", settings.periodsPerDay)
                s.put("periodDurationMin", settings.periodDurationMin)
                s.put("breakBetweenPeriodsMin", settings.breakBetweenPeriodsMin)
                s.put("lunchBreakMin", settings.lunchBreakMin)
                s.put("lunchAfterPeriod", settings.lunchAfterPeriod)
                s.put("firstPeriodStartHour", settings.firstPeriodStartHour)
                s.put("firstPeriodStartMinute", settings.firstPeriodStartMinute)
                s.put("useKosenMode", settings.useKosenMode)
                s.put("periodLabelStyle", settings.periodLabelStyle.name)
                s.put("enableSemesterTimetables", settings.enableSemesterTimetables)
                s.put("secondTermStartMonth", settings.secondTermStartMonth)
                s.put("secondTermStartDay", settings.secondTermStartDay)
                s.put("useDrawerNavigation", settings.useDrawerNavigation)
                s.put("showSyncButton", settings.showSyncButton)
                s.put("addTasksToCalendar", settings.addTasksToCalendar)
                s.put("showCurrentTimeMarker", settings.showCurrentTimeMarker)
                s.put("arrivalHour", settings.arrivalHour)
                s.put("arrivalMinute", settings.arrivalMinute)
                s.put("arrivalTimeAuto", settings.arrivalTimeAuto)
                s.put("departureHour", settings.departureHour)
                s.put("departureMinute", settings.departureMinute)
                s.put("unifyTaskPlanView", settings.unifyTaskPlanView)
                s.put("showWeekdayOnDates", settings.showWeekdayOnDates)
                s.put("enableTlsSync", settings.enableTlsSync)
                s.put("useAdvancedTimeSettingsUi", settings.useAdvancedTimeSettingsUi)
                s.put("lessonStartNotificationEnabled", settings.lessonStartNotificationEnabled)
                s.put("lessonStartNotificationMinutesBefore", settings.lessonStartNotificationMinutesBefore)
                s.put("lessonStartNotificationLiveUpdatesEnabled", settings.lessonStartNotificationLiveUpdatesEnabled)
                s.put("lessonStartNotificationProgressCountsDown", settings.lessonStartNotificationProgressCountsDown)
                s.put("lessonStartNotificationLiveUpdateEarlyMinutes", settings.lessonStartNotificationLiveUpdateEarlyMinutes)
                s.put("lessonStartNotificationChipMode", settings.lessonStartNotificationChipMode.name)
                s.put("syncLessonsToCalendar", settings.syncLessonsToCalendar)
                if (settings.lessonCalendarSyncStart != null) s.put("lessonCalendarSyncStart", settings.lessonCalendarSyncStart.toString())
                if (settings.lessonCalendarSyncEnd != null) s.put("lessonCalendarSyncEnd", settings.lessonCalendarSyncEnd.toString())
                s.put("enableAbTimetable", settings.enableAbTimetable)
                s.put("enableExamTimetable", settings.enableExamTimetable)
                s.put("examPeriodsPerDay", settings.examPeriodsPerDay)
                s.put("examPeriodDurationMin", settings.examPeriodDurationMin)
                s.put("examBreakBetweenPeriodsMin", settings.examBreakBetweenPeriodsMin)
                s.put("examLunchBreakMin", settings.examLunchBreakMin)
                s.put("examLunchAfterPeriod", settings.examLunchAfterPeriod)
                s.put("examFirstPeriodStartHour", settings.examFirstPeriodStartHour)
                s.put("examFirstPeriodStartMinute", settings.examFirstPeriodStartMinute)
                s.put("examArrivalHour", settings.examArrivalHour)
                s.put("examArrivalMinute", settings.examArrivalMinute)
            })
        }

        root.put("lessons", org.json.JSONArray().also { arr ->
            lessons.forEach { lesson ->
                arr.put(org.json.JSONObject().also { obj ->
                    obj.put("academicYear", lesson.academicYear)
                    obj.put("timetableTerm", lesson.timetableTerm.name)
                    obj.put("dayOfWeek", lesson.dayOfWeek)
                    obj.put("slotIndex", lesson.slotIndex)
                    obj.put("mode", lesson.mode.name)
                    obj.put("weeklySubject", lesson.weeklySubject)
                    obj.put("weeklyTeacher", lesson.weeklyTeacher)
                    if (lesson.weeklyLocation != null) obj.put("weeklyLocation", lesson.weeklyLocation)
                    obj.put("aSubject", lesson.aSubject)
                    obj.put("aTeacher", lesson.aTeacher)
                    if (lesson.aLocation != null) obj.put("aLocation", lesson.aLocation)
                    obj.put("bSubject", lesson.bSubject)
                    obj.put("bTeacher", lesson.bTeacher)
                    if (lesson.bLocation != null) obj.put("bLocation", lesson.bLocation)
                    if (lesson.inactiveModeDraftsJson != "[]") obj.put("inactiveModeDrafts", org.json.JSONArray(lesson.inactiveModeDraftsJson))
                })
            }
        })

        root.put("longBreaks", org.json.JSONArray().also { arr ->
            longBreaks.forEach { lb ->
                arr.put(org.json.JSONObject().also { obj ->
                    obj.put("name", lb.name)
                    obj.put("startDate", lb.startDate.toString())
                    obj.put("endDate", lb.endDate.toString())
                })
            }
        })

        root.put("dayTypes", org.json.JSONArray().also { arr ->
            dayTypes.forEach { dt ->
                arr.put(org.json.JSONObject().also { obj ->
                    obj.put("date", dt.date.toString())
                    obj.put("dayType", dt.dayType.name)
                    if (dt.overrideLessonDayOfWeek != null) obj.put("overrideLessonDayOfWeek", dt.overrideLessonDayOfWeek)
                    if (dt.overrideLessonDayType != null) obj.put("overrideLessonDayType", dt.overrideLessonDayType.name)
                    if (dt.holidaySpecialLabel != null) obj.put("holidaySpecialLabel", dt.holidaySpecialLabel.name)
                    if (dt.schoolEventName != null) obj.put("schoolEventName", dt.schoolEventName)
                    if (dt.schoolEventKind != null) obj.put("schoolEventKind", dt.schoolEventKind)
                })
            }
        })

        root.put("tasks", org.json.JSONArray().also { arr ->
            tasks.forEach { task ->
                arr.put(org.json.JSONObject().also { obj ->
                    if (task.lessonId != null) obj.put("lessonId", task.lessonId)
                    task.lessonId?.let { lessonsById[it] }?.let { obj.put("lessonReference", lessonReferenceToJson(it)) }
                    if (task.extraLessonId != null) obj.put("extraLessonId", task.extraLessonId)
                    obj.put("subject", task.subject)
                    if (task.teacher != null) obj.put("teacher", task.teacher)
                    obj.put("title", task.title)
                    if (task.description != null) obj.put("description", task.description)
                    obj.put("dueDate", task.dueDate.toString())
                    obj.put("dueHour", task.dueHour)
                    obj.put("dueMinute", task.dueMinute)
                    obj.put("isCompleted", task.isCompleted)
                    if (task.completedDate != null) obj.put("completedDate", task.completedDate.toString())
                    obj.put("createdDate", task.createdDate.toString())
                    obj.put("priority", task.priority)
                    obj.put("useTeacherMatching", task.useTeacherMatching)
                    obj.put("reminderEnabled", task.reminderEnabled)
                    if (task.reminderDate != null) obj.put("reminderDate", task.reminderDate.toString())
                    obj.put("reminderHour", task.reminderHour)
                    obj.put("reminderMinute", task.reminderMinute)
                    task.submissionUrl?.let { obj.put("submissionUrl", it) }
                    if (task.attachments.isNotEmpty()) obj.put("attachments", task.attachments.toAttachmentJson())
                })
            }
        })

        root.put("plans", org.json.JSONArray().also { arr ->
            plans.forEach { plan ->
                arr.put(org.json.JSONObject().also { obj ->
                    if (plan.lessonId != null) obj.put("lessonId", plan.lessonId)
                    plan.lessonId?.let { lessonsById[it] }?.let { obj.put("lessonReference", lessonReferenceToJson(it)) }
                    if (plan.extraLessonId != null) obj.put("extraLessonId", plan.extraLessonId)
                    obj.put("subject", plan.subject)
                    if (plan.teacher != null) obj.put("teacher", plan.teacher)
                    obj.put("title", plan.title)
                    if (plan.description != null) obj.put("description", plan.description)
                    obj.put("dueDate", plan.dueDate.toString())
                    obj.put("dueHour", plan.dueHour)
                    obj.put("dueMinute", plan.dueMinute)
                    obj.put("isCompleted", plan.isCompleted)
                    if (plan.completedDate != null) obj.put("completedDate", plan.completedDate.toString())
                    obj.put("createdDate", plan.createdDate.toString())
                    obj.put("priority", plan.priority)
                    obj.put("useTeacherMatching", plan.useTeacherMatching)
                    obj.put("reminderEnabled", plan.reminderEnabled)
                    if (plan.reminderDate != null) obj.put("reminderDate", plan.reminderDate.toString())
                    obj.put("reminderHour", plan.reminderHour)
                    obj.put("reminderMinute", plan.reminderMinute)
                    plan.submissionUrl?.let { obj.put("submissionUrl", it) }
                    if (plan.attachments.isNotEmpty()) obj.put("attachments", plan.attachments.toAttachmentJson())
                })
            }
        })

        root.put("cancelledLessons", org.json.JSONArray().also { arr ->
            cancelledLessons.forEach { cl ->
                arr.put(org.json.JSONObject().also { obj ->
                    obj.put("date", cl.date.toString())
                    obj.put("slotIndex", cl.slotIndex)
                    obj.put("createdAt", cl.createdAt)
                })
            }
        })

        root.put("changedLessons", org.json.JSONArray().also { arr ->
            changedLessons.forEach { changed ->
                arr.put(org.json.JSONObject().also { obj ->
                    obj.put("date", changed.date.toString())
                    obj.put("slotIndex", changed.slotIndex)
                    obj.put("subject", changed.subject)
                    obj.put("teacher", changed.teacher)
                    if (changed.location != null) obj.put("location", changed.location)
                    obj.put("createdAt", changed.createdAt)
                })
            }
        })

        root.put("lessonNotes", org.json.JSONArray().also { arr ->
            lessonNotes.forEach { note ->
                arr.put(org.json.JSONObject().also { obj ->
                    obj.put("date", note.date.toString())
                    obj.put("slotIndex", note.slotIndex)
                    obj.put("text", note.text)
                    obj.put("updatedAt", note.updatedAt)
                })
            }
        })

        root.put("examDaySchedules", org.json.JSONArray().also { arr ->
            examDaySchedules.forEach { schedule ->
                arr.put(org.json.JSONObject().also { obj ->
                    obj.put("date", schedule.date.toString())
                    obj.put("arrivalHour", schedule.arrivalHour)
                    obj.put("arrivalMinute", schedule.arrivalMinute)
                    obj.put("examName", schedule.examName)
                    obj.put("updatedAt", schedule.updatedAt)
                })
            }
        })

        root.put("examLessons", org.json.JSONArray().also { arr ->
            examLessons.forEach { lesson ->
                arr.put(examLessonToJson(lesson))
            }
        })

        root.put("lessonNotificationExclusions", org.json.JSONArray().also { arr ->
            lessonNotificationExclusions.forEach { exclusion ->
                arr.put(org.json.JSONObject().also { obj ->
                    obj.put("subject", exclusion.subject)
                    if (exclusion.teacher != null) obj.put("teacher", exclusion.teacher)
                    obj.put("matchTeacher", exclusion.matchTeacher)
                    obj.put("createdAt", exclusion.createdAt)
                })
            }
        })

        dao.exportRecords(root, DATASET_TASKS, tasks.map { it.id }, tasks.map { it.updatedAt }, backup = true)
        dao.exportRecords(root, DATASET_PLANS, plans.map { it.id }, plans.map { it.updatedAt }, backup = true)
        return root
    }

    suspend fun exportSyncPayload(): org.json.JSONObject = db.withTransaction {
        val settings = dao.getSettings()
        val lessons = dao.getLessonsOnce()
        val lessonGroups = lessons.groupBy {
            LessonSyncPartition(it.academicYear, it.timetableTerm).datasetKey
        }
        val extraGroups = dao.getSktjfExtraLessons().groupBy {
            val term = when (it.term) { "S" -> TimetableTerm.FIRST; "F" -> TimetableTerm.SECOND; else -> error("Invalid term") }
            LessonSyncPartition(it.academicYear, term).datasetKey
        }
        val selectionGroups = dao.getSktjfSelectionGroups().groupBy {
            val term = when (it.term) { "S" -> TimetableTerm.FIRST; "F" -> TimetableTerm.SECOND; else -> error("Invalid term") }
            LessonSyncPartition(it.academicYear, term).datasetKey
        }
        val sourceStates = dao.getSktjfSourceStates()
        val timedReplacements = sourceStates.filter { decodeReplacedTimedSlots(it.replacedTimedSlotsJson).isNotEmpty() }.groupBy {
            val term = if (it.term == "S") TimetableTerm.FIRST else TimetableTerm.SECOND
            LessonSyncPartition(it.academicYear, term).datasetKey
        }
        val longBreaks = dao.getLongBreaksOnce()
        val dayTypes = dao.getDayTypesOnce()
        val tasks = dao.getTasksOnce()
        val plans = dao.getPlansOnce()
        val lessonsById = lessons.associateBy { it.id }
        val changedLessons = dao.getChangedLessonsOnce()
        val lessonNotes = dao.getLessonNotesOnce()
        val examDaySchedules = dao.getExamDaySchedulesOnce()
        val examLessons = dao.getExamLessonsOnce()
        val profile = dao.getSyncProfile()
        val datasetMetaByKey = dao.getAllSyncDatasetMeta().associateBy { it.datasetKey }
        val lessonPartitionKeys = (
            lessonGroups.keys + extraGroups.keys + selectionGroups.keys + timedReplacements.keys + datasetMetaByKey.keys.filter { lessonSyncPartition(it) != null }
        ).toSortedSet()

        val root = org.json.JSONObject().putCurrentSyncProtocolVersion()
        root.put(
            SECOND_TERM_START_SYNC_KEY,
            "${settings?.secondTermStartMonth ?: 10}-${settings?.secondTermStartDay ?: 1}"
        )
        root.put("device", org.json.JSONObject().also { d ->
            d.put("deviceId", profile?.deviceId ?: "")
            d.put("deviceName", profile?.deviceName ?: "")
        })

        // 時限置換の受け入れ可否だけを共有し、公式データの出所は移送しない。
        root.put("timedSources", org.json.JSONArray(sourceStates.map {
            val term = if (it.term == "S") TimetableTerm.FIRST else TimetableTerm.SECOND
            LessonSyncPartition(it.academicYear, term).datasetKey + "/" + it.classId
        }.sorted()))
        val meta = org.json.JSONObject()
        (SYNC_DATASET_KEYS.filter { it != DATASET_LESSONS } + lessonPartitionKeys).forEach { key ->
            val datasetMeta = datasetMetaByKey[key]
            meta.put(key, org.json.JSONObject().also { m ->
                m.put("updatedAt", datasetMeta?.lastUpdatedAt ?: 0L)
                m.put("updatedByDeviceId", datasetMeta?.lastUpdatedByDeviceId ?: (profile?.deviceId ?: ""))
            })
        }
        root.put("metadata", meta)

        lessonPartitionKeys.forEach { key ->
            val group = lessonGroups[key].orEmpty()
            root.put(key, org.json.JSONArray().also { arr ->
            group.forEach { lesson ->
                arr.put(org.json.JSONObject().also { obj ->
                    obj.put("academicYear", lesson.academicYear)
                    obj.put("timetableTerm", lesson.timetableTerm.name)
                    obj.put("dayOfWeek", lesson.dayOfWeek)
                    obj.put("slotIndex", lesson.slotIndex)
                    obj.put("mode", lesson.mode.name)
                    obj.put("weeklySubject", lesson.weeklySubject)
                    obj.put("weeklyTeacher", lesson.weeklyTeacher)
                    if (lesson.weeklyLocation != null) obj.put("weeklyLocation", lesson.weeklyLocation)
                    obj.put("aSubject", lesson.aSubject)
                    obj.put("aTeacher", lesson.aTeacher)
                    if (lesson.aLocation != null) obj.put("aLocation", lesson.aLocation)
                    obj.put("bSubject", lesson.bSubject)
                    obj.put("bTeacher", lesson.bTeacher)
                    if (lesson.bLocation != null) obj.put("bLocation", lesson.bLocation)
                })
            }
            val extra = SktjfExtraLessonBackup.encode(extraGroups[key].orEmpty())
            for (index in 0 until extra.length()) arr.put(extra.getJSONObject(index).put("recordType", "sktjf-extra"))
            val selections = SktjfSelectionGroupBackup.encode(selectionGroups[key].orEmpty())
            for (index in 0 until selections.length()) arr.put(selections.getJSONObject(index).put("recordType", "sktjf-selection"))
            timedReplacements[key].orEmpty().forEach { state ->
                arr.put(org.json.JSONObject().put("recordType", "sktjf-timed-replacement")
                    .put("classId", state.classId).put("slots", org.json.JSONArray(state.replacedTimedSlotsJson)))
            }
            })
        }

        root.put(DATASET_LONG_BREAKS, org.json.JSONArray().also { arr ->
            longBreaks.forEach { lb ->
                arr.put(org.json.JSONObject().also { obj ->
                    obj.put("name", lb.name)
                    obj.put("startDate", lb.startDate.toString())
                    obj.put("endDate", lb.endDate.toString())
                })
            }
        })

        root.put(DATASET_DAY_TYPES, org.json.JSONArray().also { arr ->
            dayTypes.forEach { dt ->
                arr.put(org.json.JSONObject().also { obj ->
                    obj.put("date", dt.date.toString())
                    obj.put("dayType", dt.dayType.name)
                    if (dt.overrideLessonDayOfWeek != null) obj.put("overrideLessonDayOfWeek", dt.overrideLessonDayOfWeek)
                    if (dt.overrideLessonDayType != null) obj.put("overrideLessonDayType", dt.overrideLessonDayType.name)
                    if (dt.holidaySpecialLabel != null) obj.put("holidaySpecialLabel", dt.holidaySpecialLabel.name)
                    if (dt.schoolEventName != null) obj.put("schoolEventName", dt.schoolEventName)
                    if (dt.schoolEventKind != null) obj.put("schoolEventKind", dt.schoolEventKind)
                })
            }
        })

        root.put(DATASET_TASKS, org.json.JSONArray().also { arr ->
            tasks.forEach { task ->
                arr.put(org.json.JSONObject().also { obj ->
                    task.lessonId?.let { lessonsById[it] }?.let { obj.put("lessonReference", lessonReferenceToJson(it)) }
                    if (task.extraLessonId != null) obj.put("extraLessonId", task.extraLessonId)
                    obj.put("subject", task.subject)
                    if (task.teacher != null) obj.put("teacher", task.teacher)
                    obj.put("title", task.title)
                    if (task.description != null) obj.put("description", task.description)
                    obj.put("dueDate", task.dueDate.toString())
                    obj.put("dueHour", task.dueHour)
                    obj.put("dueMinute", task.dueMinute)
                    obj.put("isCompleted", task.isCompleted)
                    if (task.completedDate != null) obj.put("completedDate", task.completedDate.toString())
                    obj.put("createdDate", task.createdDate.toString())
                    obj.put("priority", task.priority)
                    obj.put("useTeacherMatching", task.useTeacherMatching)
                    obj.put("reminderEnabled", task.reminderEnabled)
                    if (task.reminderDate != null) obj.put("reminderDate", task.reminderDate.toString())
                    obj.put("reminderHour", task.reminderHour)
                    obj.put("reminderMinute", task.reminderMinute)
                    task.submissionUrl?.let { obj.put("submissionUrl", it) }
                    if (task.attachments.isNotEmpty()) obj.put("attachments", task.attachments.toAttachmentJson())
                })
            }
        })

        root.put(DATASET_PLANS, org.json.JSONArray().also { arr ->
            plans.forEach { plan ->
                arr.put(org.json.JSONObject().also { obj ->
                    plan.lessonId?.let { lessonsById[it] }?.let { obj.put("lessonReference", lessonReferenceToJson(it)) }
                    if (plan.extraLessonId != null) obj.put("extraLessonId", plan.extraLessonId)
                    obj.put("subject", plan.subject)
                    if (plan.teacher != null) obj.put("teacher", plan.teacher)
                    obj.put("title", plan.title)
                    if (plan.description != null) obj.put("description", plan.description)
                    obj.put("dueDate", plan.dueDate.toString())
                    obj.put("dueHour", plan.dueHour)
                    obj.put("dueMinute", plan.dueMinute)
                    obj.put("isCompleted", plan.isCompleted)
                    if (plan.completedDate != null) obj.put("completedDate", plan.completedDate.toString())
                    obj.put("createdDate", plan.createdDate.toString())
                    obj.put("priority", plan.priority)
                    obj.put("useTeacherMatching", plan.useTeacherMatching)
                    obj.put("reminderEnabled", plan.reminderEnabled)
                    if (plan.reminderDate != null) obj.put("reminderDate", plan.reminderDate.toString())
                    obj.put("reminderHour", plan.reminderHour)
                    obj.put("reminderMinute", plan.reminderMinute)
                    plan.submissionUrl?.let { obj.put("submissionUrl", it) }
                    if (plan.attachments.isNotEmpty()) obj.put("attachments", plan.attachments.toAttachmentJson())
                })
            }
        })

        val cancelledLessons = dao.getCancelledLessonsOnce()
        root.put(DATASET_CANCELLED_LESSONS, org.json.JSONArray().also { arr ->
            cancelledLessons.forEach { cl ->
                arr.put(org.json.JSONObject().also { obj ->
                    obj.put("date", cl.date.toString())
                    obj.put("slotIndex", cl.slotIndex)
                    obj.put("createdAt", cl.createdAt)
                })
            }
        })

        root.put(DATASET_CHANGED_LESSONS, org.json.JSONArray().also { arr ->
            changedLessons.forEach { changed ->
                arr.put(org.json.JSONObject().also { obj ->
                    obj.put("date", changed.date.toString())
                    obj.put("slotIndex", changed.slotIndex)
                    obj.put("subject", changed.subject)
                    obj.put("teacher", changed.teacher)
                    if (changed.location != null) obj.put("location", changed.location)
                    obj.put("createdAt", changed.createdAt)
                })
            }
        })

        root.put(DATASET_LESSON_NOTES, org.json.JSONArray().also { arr ->
            lessonNotes.forEach { note ->
                arr.put(org.json.JSONObject().also { obj ->
                    obj.put("date", note.date.toString())
                    obj.put("slotIndex", note.slotIndex)
                    obj.put("text", note.text)
                    obj.put("updatedAt", note.updatedAt)
                })
            }
        })

        root.put(DATASET_EXAM_TIMETABLES, org.json.JSONObject().also { exam ->
            exam.put("days", org.json.JSONArray().also { arr ->
                examDaySchedules.forEach { schedule ->
                    arr.put(org.json.JSONObject().also { obj ->
                        obj.put("date", schedule.date.toString())
                        obj.put("arrivalHour", schedule.arrivalHour)
                        obj.put("arrivalMinute", schedule.arrivalMinute)
                        obj.put("examName", schedule.examName)
                        obj.put("updatedAt", schedule.updatedAt)
                    })
                }
            })
            exam.put("lessons", org.json.JSONArray().also { arr ->
                examLessons.forEach { lesson -> arr.put(examLessonToJson(lesson)) }
            })
        })

        dao.exportRecords(root, DATASET_TASKS, tasks.map { it.id }, tasks.map { it.updatedAt }, backup = false)
        dao.exportRecords(root, DATASET_PLANS, plans.map { it.id }, plans.map { it.updatedAt }, backup = false)
        dao.exportRecordBases(root, datasetMetaByKey)
        root
    }

    suspend fun applySyncPayload(incoming: org.json.JSONObject, current: org.json.JSONObject?, calendar: SyncCalendarChanges) {
        val touchedDatasets = mutableSetOf<String>()
        val payload = if (current == null) incoming else {
            val delta = org.json.JSONObject()
            val datasets = syncDatasetKeys(incoming).toSet()
            for (key in incoming.keys()) {
                if (key in datasets && current.opt(key)?.toString() == incoming.get(key).toString()) {
                    // 同じ授業・予定は再登録しない。最終同期の記録だけを揃える。
                    touchedDatasets += key
                } else delta.put(key, incoming.get(key))
            }
            delta
        }
        requireCurrentSyncProtocol(payload)
        val settings = dao.getSettings()
        require(
            payload.optString(SECOND_TERM_START_SYNC_KEY) ==
                "${settings?.secondTermStartMonth ?: 10}-${settings?.secondTermStartDay ?: 1}"
        ) { "後期開始日の設定が端末間で異なります。両方の端末で同じ日付を設定してください。" }
        repository.verifyAttachmentFiles(uniqueAttachmentRefs(incoming.allAttachmentRefs()))

        // 授業の再リンクは置き換えた学期だけ。日程の置換は授業IDに影響しない。
        val partitions = payload.lessonPartitionKeys().sorted()

        // Tasks and plans are only replaced after all timetable partitions have been applied.
        val referencedIds = if (partitions.isEmpty()) emptySet() else dao.getReferencedLessonIds().toHashSet()
        partitions.forEach { key ->
            val partition = checkNotNull(lessonSyncPartition(key))
            val arr = payload.getJSONArray(key)
            val importedLessons = mutableListOf<LessonEntity>()
            val extraRecords = org.json.JSONArray()
            val selectionRecords = org.json.JSONArray()
            val timedReplacements = mutableMapOf<String, String>()
            for (i in 0 until arr.length()) {
                val obj = requireNotNull(arr.optJSONObject(i)) { "時間割の同期データが不正です。" }
                if (obj.has("recordType")) {
                    if (obj.get("recordType") == "sktjf-timed-replacement") {
                        require(obj.keys().asSequence().toSet() == setOf("recordType", "classId", "slots"))
                        val classId = obj.get("classId") as? String ?: error("時間割の同期データが不正です。")
                        require(Regex("^(1-[1-4]|[2-5][MEIB])$").matches(classId))
                        val slots = obj.getJSONArray("slots").toString()
                        require(decodeReplacedTimedSlots(slots).isNotEmpty() && timedReplacements.put(classId, slots) == null)
                        continue
                    }
                    val target = when(obj.get("recordType")) {
                        "sktjf-extra" -> extraRecords
                        "sktjf-selection" -> selectionRecords
                        else -> error("時間割の同期データが不正です。")
                    }
                    target.put(org.json.JSONObject(obj.toString()).also { it.remove("recordType") })
                    continue
                }
                require(obj.optInt("academicYear") == partition.academicYear &&
                    obj.optString("timetableTerm") == partition.term.name
                ) { "時間割の年度・学期が一致しません。" }
                require(obj.optInt("dayOfWeek") in 1..5 && obj.optInt("slotIndex") in 0..11) {
                    "時間割の曜日・時限が不正です。"
                }
                importedLessons += LessonEntity(
                    academicYear = partition.academicYear,
                    timetableTerm = partition.term,
                    dayOfWeek = obj.optInt("dayOfWeek"),
                    slotIndex = obj.optInt("slotIndex"),
                    mode = runCatching { LessonMode.valueOf(obj.optString("mode", "WEEKLY")) }.getOrElse { LessonMode.WEEKLY },
                    weeklySubject = obj.optString("weeklySubject", ""),
                    weeklyTeacher = obj.optString("weeklyTeacher", ""),
                    weeklyLocation = obj.optString("weeklyLocation", "").takeIf { it.isNotBlank() },
                    aSubject = obj.optString("aSubject", ""),
                    aTeacher = obj.optString("aTeacher", ""),
                    aLocation = obj.optString("aLocation", "").takeIf { it.isNotBlank() },
                    bSubject = obj.optString("bSubject", ""),
                    bTeacher = obj.optString("bTeacher", ""),
                    bLocation = obj.optString("bLocation", "").takeIf { it.isNotBlank() }
                )
            }
            val extras = SktjfExtraLessonBackup.decode(extraRecords)
            val selections = SktjfSelectionGroupBackup.decode(selectionRecords)
            val termCode = if (partition.term == TimetableTerm.FIRST) "S" else "F"
            val localStates = dao.getSktjfSourceStatesForPartition(partition.academicYear, termCode)
            require(timedReplacements.keys.all { id -> localStates.any { it.classId == id } }) {
                "先に両端末で同じ公式時間割を取り込んでください。"
            }
            if (localStates.isNotEmpty()) dao.upsertSktjfSourceStates(localStates.map {
                it.copy(requiresRelinking = true, replacedTimedSlotsJson = timedReplacements[it.classId] ?: "[]")
            })
            require(extras.all { it.academicYear == partition.academicYear && it.term == termCode }) { "時間割の年度・学期が一致しません。" }
            require(selections.all { it.academicYear == partition.academicYear && it.term == termCode }) { "時間割の年度・学期が一致しません。" }
            if (extras.isNotEmpty()) {
                val otherIds = dao.getOtherSktjfExtraLessonIds(partition.academicYear, termCode).toHashSet()
                require(extras.none { it.id in otherIds }) { "追加授業の識別子が重複しています。" }
            }
            touchedDatasets += key
            val previousRows = dao.getLessonsForYears(partition.academicYear, partition.academicYear)
                .filter { it.timetableTerm == partition.term }
            val previousByKey = previousRows.associateBy { it.lessonKey() }
            val importedKeys = importedLessons.map { it.lessonKey() }.toSet()
            val retainedEmptyRows = previousRows.filter {
                it.lessonKey() !in importedKeys && (it.id in referencedIds || it.inactiveModeDraftsJson != "[]")
            }.map {
                it.copy(mode = LessonMode.WEEKLY, weeklySubject = "", weeklyTeacher = "", weeklyLocation = null,
                    aSubject = "", aTeacher = "", aLocation = null, bSubject = "", bTeacher = "", bLocation = null)
            }
            dao.deleteLessonsForPartition(partition.academicYear, partition.term)
            importedLessons.forEach {
                val previous = previousByKey[it.lessonKey()]
                dao.upsertLesson(it.copy(id = previous?.id ?: 0, inactiveModeDraftsJson = previous?.inactiveModeDraftsJson ?: "[]"))
            }
            retainedEmptyRows.forEach { dao.upsertLesson(it) }
            dao.deleteSktjfExtraLessonsForPartition(partition.academicYear, termCode)
            if (extras.isNotEmpty()) dao.upsertSktjfExtraLessons(extras)
            dao.deleteSktjfSelectionGroupsForPartition(partition.academicYear, termCode)
            if (selections.isNotEmpty()) dao.upsertSktjfSelectionGroups(selections)
        }

        payload.optJSONArray(DATASET_LONG_BREAKS)?.let { arr ->
            touchedDatasets += DATASET_LONG_BREAKS
            dao.deleteAllLongBreaks()
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                val startDate = LocalDate.parse(obj.getString("startDate"))
                val endDate = LocalDate.parse(obj.getString("endDate"))
                require(startDate <= endDate)
                dao.upsertLongBreak(LongBreakEntity(name = obj.optString("name", ""), startDate = startDate, endDate = endDate))
            }
        }

        payload.optJSONArray(DATASET_DAY_TYPES)?.let { arr ->
            touchedDatasets += DATASET_DAY_TYPES
            val incoming = mutableListOf<DayTypeEntity>()
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                val date = LocalDate.parse(obj.getString("date"))
                val dayType = DayType.valueOf(obj.getString("dayType"))
                val overrideDow = if (obj.isNull("overrideLessonDayOfWeek")) null
                    else obj.getInt("overrideLessonDayOfWeek").also { require(it in 1..7) }
                val overrideDt = if (obj.isNull("overrideLessonDayType")) null else DayType.valueOf(obj.getString("overrideLessonDayType"))
                val holidaySpecialLabel = if (obj.isNull("holidaySpecialLabel")) null else HolidaySpecialLabel.valueOf(obj.getString("holidaySpecialLabel"))
                incoming.add(
                    DayTypeEntity(
                        date = date,
                        dayType = dayType,
                        overrideLessonDayOfWeek = overrideDow,
                        overrideLessonDayType = overrideDt,
                        holidaySpecialLabel = if (dayType == DayType.HOLIDAY) holidaySpecialLabel else null,
                        schoolEventName = obj.optString("schoolEventName", "").takeIf { it.isNotBlank() && it.length <= 1000 },
                        schoolEventKind = obj.optString("schoolEventKind", "").takeIf { it.isNotBlank() && it.length <= 64 }
                    )
                )
            }
            require(incoming.distinctBy { it.date }.size == incoming.size)
            dao.replaceCalendarDays(dao.getDayTypesOnce(), incoming)
        }

        // 差分から外れた学期でも、統合後の課題・予定が参照する空きコマを両端末で確保する。
        val syncedLessonsByKey = dao.getLessonsOnce().associateBy { it.lessonKey() }.toMutableMap()
        val extraIds = dao.getSktjfExtraLessons().mapTo(hashSetOf()) { it.id }
        for (key in recordDatasets) {
            val rows = incoming.optJSONArray(key) ?: continue
            for (index in 0 until rows.length()) {
                val row = rows.getJSONObject(index)
                if (row.has("extraLessonId")) require(row.getString("extraLessonId") in extraIds) {
                    "課題・予定に関連する追加授業がありません。時間割の選択を確認してください。"
                }
                if (!row.has("lessonReference")) continue
                val ref = requireNotNull(lessonReferenceFromJson(row.getJSONObject("lessonReference")))
                if (ref in syncedLessonsByKey) continue
                require(ref.dayOfWeek in 1..5)
                val empty = LessonEntity(academicYear = ref.academicYear, timetableTerm = ref.timetableTerm,
                    dayOfWeek = ref.dayOfWeek, slotIndex = ref.slotIndex, mode = LessonMode.WEEKLY,
                    weeklySubject = "", weeklyTeacher = "", aSubject = "", aTeacher = "", bSubject = "", bTeacher = "")
                dao.upsertLesson(empty)
                syncedLessonsByKey[ref] = checkNotNull(dao.getLesson(ref.academicYear, ref.timetableTerm, ref.dayOfWeek, ref.slotIndex))
            }
        }
        payload.optJSONArray(DATASET_TASKS)?.let { arr ->
            touchedDatasets += DATASET_TASKS
            val existing = dao.getTasksOnce().associateBy { it.id }
            dao.applyRecords("tasks", arr, incoming.agreement("tasks") != null, { id ->
                existing[id]?.let { calendar.deleted(it.calendarEventId, it.reminderCalendarEventId) }
                dao.deleteTask(id)
            }) { obj, id ->
                val previous = existing[id]
                val dueDate = LocalDate.parse(obj.getString("dueDate"))
                val createdDate = LocalDate.parse(obj.getString("createdDate"))
                val completedDate = if (obj.has("completedDate")) runCatching { java.time.LocalDate.parse(obj.optString("completedDate")) }.getOrNull() else null
                val reminderDate = if (obj.has("reminderDate")) runCatching { java.time.LocalDate.parse(obj.optString("reminderDate")) }.getOrNull() else null
                val next = TaskEntity(
                    id = id ?: 0L,
                    calendarEventId = previous?.calendarEventId,
                    lessonId = lessonReferenceFromJson(obj.optJSONObject("lessonReference"))?.let { syncedLessonsByKey[it]?.id },
                    extraLessonId = obj.optString("extraLessonId", "").takeIf { EXTRA_LESSON_ID.matches(it) },
                    subject = obj.optString("subject", ""),
                    teacher = if (obj.has("teacher")) obj.getString("teacher") else null,
                    title = obj.optString("title", ""),
                    description = if (obj.has("description")) obj.getString("description") else null,
                    dueDate = dueDate,
                    dueHour = obj.optInt("dueHour", 23),
                    dueMinute = obj.optInt("dueMinute", 59),
                    isCompleted = obj.optBoolean("isCompleted", false),
                    completedDate = completedDate,
                    createdDate = createdDate,
                    updatedAt = obj.getLong("updatedAt"),
                    priority = obj.optInt("priority", 0),
                    useTeacherMatching = obj.optBoolean("useTeacherMatching", false),
                    reminderEnabled = obj.optBoolean("reminderEnabled", false),
                    reminderDate = reminderDate,
                    reminderHour = obj.optInt("reminderHour", 20),
                    submissionUrl = obj.submissionUrl(),
                    attachments = obj.attachmentRefs(),
                    reminderMinute = obj.optInt("reminderMinute", 0),
                    reminderCalendarEventId = previous?.reminderCalendarEventId
                )
                if (previous != next) {
                    if (next.calendarEventId != null || next.reminderCalendarEventId != null) calendar.tasks += next
                    val inserted = dao.upsertTask(next)
                    id ?: inserted
                } else previous.id
            }
        }

        payload.optJSONArray(DATASET_PLANS)?.let { arr ->
            touchedDatasets += DATASET_PLANS
            val existing = dao.getPlansOnce().associateBy { it.id }
            dao.applyRecords("plans", arr, incoming.agreement("plans") != null, { id ->
                existing[id]?.let { calendar.deleted(it.calendarEventId, it.reminderCalendarEventId) }
                dao.deletePlan(id)
            }) { obj, id ->
                val previous = existing[id]
                val dueDate = LocalDate.parse(obj.getString("dueDate"))
                val createdDate = LocalDate.parse(obj.getString("createdDate"))
                val completedDate = if (obj.has("completedDate")) runCatching { java.time.LocalDate.parse(obj.optString("completedDate")) }.getOrNull() else null
                val reminderDate = if (obj.has("reminderDate")) runCatching { java.time.LocalDate.parse(obj.optString("reminderDate")) }.getOrNull() else null
                val next = PlanEntity(
                    id = id ?: 0L,
                    calendarEventId = previous?.calendarEventId,
                    lessonId = lessonReferenceFromJson(obj.optJSONObject("lessonReference"))?.let { syncedLessonsByKey[it]?.id },
                    extraLessonId = obj.optString("extraLessonId", "").takeIf { EXTRA_LESSON_ID.matches(it) },
                    subject = obj.optString("subject", ""),
                    teacher = if (obj.has("teacher")) obj.getString("teacher") else null,
                    title = obj.optString("title", ""),
                    description = if (obj.has("description")) obj.getString("description") else null,
                    dueDate = dueDate,
                    dueHour = obj.optInt("dueHour", 23),
                    dueMinute = obj.optInt("dueMinute", 59),
                    isCompleted = obj.optBoolean("isCompleted", false),
                    completedDate = completedDate,
                    createdDate = createdDate,
                    updatedAt = obj.getLong("updatedAt"),
                    priority = obj.optInt("priority", 0),
                    useTeacherMatching = obj.optBoolean("useTeacherMatching", false),
                    reminderEnabled = obj.optBoolean("reminderEnabled", false),
                    reminderDate = reminderDate,
                    reminderHour = obj.optInt("reminderHour", 20),
                    submissionUrl = obj.submissionUrl(),
                    attachments = obj.attachmentRefs(),
                    reminderMinute = obj.optInt("reminderMinute", 0),
                    reminderCalendarEventId = previous?.reminderCalendarEventId
                )
                if (previous != next) {
                    if (next.calendarEventId != null || next.reminderCalendarEventId != null) calendar.plans += next
                    val inserted = dao.upsertPlan(next)
                    id ?: inserted
                } else previous.id
            }
        }

        payload.optJSONArray(DATASET_CANCELLED_LESSONS)?.let { arr ->
            touchedDatasets += DATASET_CANCELLED_LESSONS
            dao.deleteAllCancelledLessons()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val date = runCatching { java.time.LocalDate.parse(obj.optString("date")) }.getOrNull() ?: continue
                val slotIndex = obj.optInt("slotIndex", -1)
                if (slotIndex < 0) continue
                dao.upsertCancelledLesson(CancelledLessonEntity(
                    date = date,
                    slotIndex = slotIndex,
                    createdAt = obj.optLong("createdAt", System.currentTimeMillis())
                ))
            }
        }

        payload.optJSONArray(DATASET_CHANGED_LESSONS)?.let { arr ->
            touchedDatasets += DATASET_CHANGED_LESSONS
            dao.deleteAllChangedLessons()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val date = runCatching { java.time.LocalDate.parse(obj.optString("date")) }.getOrNull() ?: continue
                val slotIndex = obj.optInt("slotIndex", -1)
                val subject = obj.optString("subject", "").trim()
                if (slotIndex < 0 || subject.isBlank()) continue
                dao.upsertChangedLesson(
                    ChangedLessonEntity(
                        date = date,
                        slotIndex = slotIndex,
                        subject = subject,
                        teacher = obj.optString("teacher", "").trim(),
                        location = obj.optString("location", "").takeIf { it.isNotBlank() },
                        createdAt = obj.optLong("createdAt", System.currentTimeMillis())
                    )
                )
            }
        }

        payload.optJSONArray(DATASET_LESSON_NOTES)?.let { arr ->
            touchedDatasets += DATASET_LESSON_NOTES
            dao.deleteAllLessonNotes()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val date = runCatching { java.time.LocalDate.parse(obj.optString("date")) }.getOrNull() ?: continue
                val slotIndex = obj.optInt("slotIndex", -1)
                val text = obj.optString("text", "").trim()
                if (slotIndex < 0 || text.isBlank()) continue
                dao.upsertLessonNote(
                    LessonNoteEntity(
                        date = date,
                        slotIndex = slotIndex,
                        text = text,
                        updatedAt = obj.optLong("updatedAt", System.currentTimeMillis())
                    )
                )
            }
        }

        payload.optJSONObject(DATASET_EXAM_TIMETABLES)?.let { exam ->
            touchedDatasets += DATASET_EXAM_TIMETABLES
            dao.deleteAllExamLessons()
            dao.deleteAllExamDaySchedules()
            exam.optJSONArray("days")?.let { days ->
                for (i in 0 until days.length()) {
                    val obj = days.optJSONObject(i) ?: continue
                    val date = runCatching { LocalDate.parse(obj.optString("date")) }.getOrNull() ?: continue
                    dao.upsertExamDaySchedule(
                        ExamDayScheduleEntity(
                            date = date,
                            arrivalHour = obj.optInt("arrivalHour", 8).coerceIn(0, 23),
                            arrivalMinute = obj.optInt("arrivalMinute", 30).coerceIn(0, 59),
                            examName = obj.optString("examName", "").trim(),
                            updatedAt = obj.optLong("updatedAt", System.currentTimeMillis())
                        )
                    )
                }
            }
            val importedLessons = mutableListOf<ExamLessonEntity>()
            exam.optJSONArray("lessons")?.let { lessons ->
                for (i in 0 until lessons.length()) {
                    examLessonFromJson(lessons.optJSONObject(i))?.let(importedLessons::add)
                }
            }
            if (importedLessons.isNotEmpty()) {
                dao.upsertExamLessons(importedLessons)
            }
        }

        val now = System.currentTimeMillis()
        val metadata = payload.optJSONObject("metadata")
        if (metadata != null && touchedDatasets.isNotEmpty()) {
            dao.upsertSyncDatasetMetaList(
                touchedDatasets.map { key ->
                    val entry = metadata.optJSONObject(key)
                    val incomingUpdatedAt = entry?.optLong("updatedAt", now) ?: now
                    SyncDatasetMetaEntity(
                        datasetKey = key,
                        lastUpdatedAt = repository.clampFutureMetaTimestamp(incomingUpdatedAt, now),
                        lastUpdatedByDeviceId = entry?.optString("updatedByDeviceId", "") ?: ""
                    )
                }
            )
        } else if (touchedDatasets.isNotEmpty()) {
            repository.touchSyncDatasetMeta(*touchedDatasets.toTypedArray())
        }
    }

    suspend fun importAllData(json: String, requireSettings: Boolean = false) =
        importAllData(org.json.JSONObject(json), requireSettings, verifiedAttachments = null)

    suspend fun importAllData(root: org.json.JSONObject, requireSettings: Boolean,
        verifiedAttachments: Map<String, Long>?) {
        val importVersion = if (root.has("version") && !root.isNull("version")) {
            root.optInt("version", -1)
        } else {
            1
        }

        when {
            importVersion == -1 -> throw IllegalArgumentException("versionフィールドの形式が不正です")
            importVersion < MIN_SUPPORTED_IMPORT_VERSION -> throw IllegalArgumentException("古すぎるJSON形式のためインポートできません")
            importVersion > CURRENT_EXPORT_VERSION -> throw IllegalArgumentException("このアプリでは新しすぎるJSON形式です")
        }

        val normalizedRoot = normalizeImportRoot(root, importVersion)
        if (importVersion >= 33) {
            // 空配列は明示的な置換。必須の配列がない場合や型が違う場合は全削除前に拒否。
            for (key in listOf("lessons", "longBreaks", "dayTypes", "cancelledLessons", "changedLessons",
                "lessonNotes", "examDaySchedules", "examLessons", "lessonNotificationExclusions",
                "sktjfSourceState", "sktjfExtraLessons", "sktjfSelectionGroups", "nittcYearTransitions", "schoolVacations")) {
                normalizedRoot.getJSONArray(key)
            }
            for (key in recordDatasets) {
                val seen = hashSetOf<String>()
                for (deleted in listOf(false, true)) {
                    val rows = normalizedRoot.getJSONArray(if (deleted) "${key}Deleted" else key)
                    for (i in 0 until rows.length()) {
                        val row = rows.getJSONObject(i)
                        row.validateRecord()
                        row.recordHistory()
                        require(row.optBoolean("deleted") == deleted && seen.add(row.getString("syncId")))
                    }
                }
            }
        }
        require(!requireSettings || normalizedRoot.optJSONObject("settings") != null)
        require(importVersion < 21 || normalizedRoot.has("nittcYearTransitions"))
        // Older backups lack this section; preserve any local mode and profile history.
        val modeProfileBackup = if (normalizedRoot.has("nittcProfile")) {
            ModeProfileBackup.decode(normalizedRoot.getJSONObject("nittcProfile"))
        } else null
        val sourceStateBackup = if (normalizedRoot.has("sktjfSourceState")) {
            SktjfSourceStateBackup.decode(normalizedRoot.getJSONArray("sktjfSourceState"), preserveLinkage = importVersion >= 25)
        } else null
        val extraLessonBackup = if (normalizedRoot.has("sktjfExtraLessons")) {
            SktjfExtraLessonBackup.decode(normalizedRoot.getJSONArray("sktjfExtraLessons"))
        } else null
        val selectionGroupBackup = if (normalizedRoot.has("sktjfSelectionGroups")) {
            SktjfSelectionGroupBackup.decode(normalizedRoot.getJSONArray("sktjfSelectionGroups"))
        } else null
        val yearTransitionBackup = if (normalizedRoot.has("nittcYearTransitions")) {
            NittcYearTransitionBackup.decode(normalizedRoot.getJSONArray("nittcYearTransitions"))
        } else null
        val vacationBackup = if (importVersion >= 26) {
            SchoolVacationBackup.decode(normalizedRoot.getJSONArray("schoolVacations"))
        } else null

        val settingsEntity = normalizedRoot.optJSONObject("settings")?.let { s ->
            val termStart = LocalDate.parse(s.getString("termStart"))
            val importedSecondTermMonth = s.optInt("secondTermStartMonth", 10)
            val importedSecondTermDay = s.optInt("secondTermStartDay", 1)
            val validSecondTermStart = jp.linkserver.nittcsc.logic.validSecondTermStart(
                importedSecondTermMonth, importedSecondTermDay
            )
            SettingsEntity(
                id = 1,
                termStart = termStart,
                termEnd = LocalDate.parse(s.getString("termEnd")),
                activeAcademicYear = s.optInt("activeAcademicYear", 0)
                    .takeIf { it > 0 } ?: academicYearForDate(termStart),
                enableLocalAi = s.optBoolean("enableLocalAi", false),
                enableNaturalLanguageTaskAdd =
                    InternalFeatureFlags.NATURAL_LANGUAGE_TASK_ADD &&
                        s.optBoolean("enableNaturalLanguageTaskAdd", false),
                enableLessonNotes = true,
                hfToken = if (s.has("hfToken") && !s.isNull("hfToken")) s.getString("hfToken") else null,
                periodsPerDay = s.optInt("periodsPerDay", 4),
                periodDurationMin = s.optInt("periodDurationMin", 90),
                breakBetweenPeriodsMin = s.optInt("breakBetweenPeriodsMin", 10),
                lunchBreakMin = s.optInt("lunchBreakMin", 60),
                lunchAfterPeriod = s.optInt("lunchAfterPeriod", 2),
                firstPeriodStartHour = s.optInt("firstPeriodStartHour", 8),
                firstPeriodStartMinute = s.optInt("firstPeriodStartMinute", 40),
                useKosenMode = s.optBoolean("useKosenMode", true),
                periodLabelStyle = runCatching {
                    PeriodLabelStyle.valueOf(s.getString("periodLabelStyle"))
                }.getOrElse {
                    if (s.optBoolean("useKosenMode", true)) {
                        PeriodLabelStyle.PAIR_KOSHI
                    } else {
                        PeriodLabelStyle.SINGLE_KOSHI
                    }
                },
                enableSemesterTimetables = s.optBoolean("enableSemesterTimetables", true),
                secondTermStartMonth = if (validSecondTermStart) importedSecondTermMonth else 10,
                secondTermStartDay = if (validSecondTermStart) importedSecondTermDay else 1,
                useDrawerNavigation = s.optBoolean("useDrawerNavigation", false),
                showSyncButton = s.optBoolean("showSyncButton", false),
                addTasksToCalendar = s.optBoolean("addTasksToCalendar", false),
                showCurrentTimeMarker = s.optBoolean("showCurrentTimeMarker", false),
                arrivalHour = s.optInt("arrivalHour", 8),
                arrivalMinute = s.optInt("arrivalMinute", 30),
                arrivalTimeAuto = s.optBoolean("arrivalTimeAuto",
                    jp.linkserver.nittcsc.logic.legacyArrivalTimeIsAutomatic(
                        s.optInt("arrivalHour", 8), s.optInt("arrivalMinute", 30))),
                departureHour = s.optInt("departureHour", -1),
                departureMinute = s.optInt("departureMinute", -1),
                unifyTaskPlanView = s.optBoolean("unifyTaskPlanView", false),
                showWeekdayOnDates = s.optBoolean("showWeekdayOnDates", false),
                enableTlsSync = s.optBoolean("enableTlsSync", false),
                useAdvancedTimeSettingsUi = s.optBoolean("useAdvancedTimeSettingsUi", false),
                lessonStartNotificationEnabled = s.optBoolean("lessonStartNotificationEnabled", false),
                lessonStartNotificationMinutesBefore = s.optInt("lessonStartNotificationMinutesBefore", 10),
                lessonStartNotificationLiveUpdatesEnabled = s.optBoolean("lessonStartNotificationLiveUpdatesEnabled", true),
                lessonStartNotificationProgressCountsDown = s.optBoolean("lessonStartNotificationProgressCountsDown", false),
                lessonStartNotificationLiveUpdateEarlyMinutes = s.optInt("lessonStartNotificationLiveUpdateEarlyMinutes", 0).coerceIn(0, 5),
                lessonStartNotificationChipMode = runCatching {
                    LessonStartNotificationChipMode.valueOf(
                        s.optString(
                            "lessonStartNotificationChipMode",
                            LessonStartNotificationChipMode.MINUTE_TEXT.name
                        )
                    )
                }.getOrDefault(LessonStartNotificationChipMode.MINUTE_TEXT),
                syncLessonsToCalendar = s.optBoolean("syncLessonsToCalendar", false),
                lessonCalendarSyncStart = s.optString("lessonCalendarSyncStart", "").takeIf { it.isNotBlank() }?.let(LocalDate::parse),
                lessonCalendarSyncEnd = s.optString("lessonCalendarSyncEnd", "").takeIf { it.isNotBlank() }?.let(LocalDate::parse),
                enableAbTimetable = s.optBoolean("enableAbTimetable", true),
                initialSetupCompleted = true,
                enableExamTimetable = importedExamTimetableEnabled(importVersion, s.optBoolean("enableExamTimetable", true)),
                examPeriodsPerDay = s.optInt("examPeriodsPerDay", 4).coerceIn(1, 12),
                examPeriodDurationMin = s.optInt("examPeriodDurationMin", 50).coerceIn(10, 180),
                examBreakBetweenPeriodsMin = s.optInt("examBreakBetweenPeriodsMin", 20).coerceIn(0, 120),
                examLunchBreakMin = s.optInt("examLunchBreakMin", 50).coerceIn(0, 180),
                examLunchAfterPeriod = s.optInt("examLunchAfterPeriod", 3).coerceIn(
                    0,
                    s.optInt("examPeriodsPerDay", 4).coerceIn(1, 12)
                ),
                examFirstPeriodStartHour = s.optInt("examFirstPeriodStartHour", 8).coerceIn(0, 23),
                examFirstPeriodStartMinute = s.optInt("examFirstPeriodStartMinute", 50).coerceIn(0, 59),
                examArrivalHour = s.optInt("examArrivalHour", 8).coerceIn(0, 23),
                examArrivalMinute = s.optInt("examArrivalMinute", 30).coerceIn(0, 59)
            )
        }

        val importedAcademicYear = settingsEntity?.activeAcademicYear
            ?: academicYearForDate(LocalDate.now())
        val lessonEntities = mutableListOf<LessonEntity>()
        normalizedRoot.optJSONArray("lessons")?.let { arr ->
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                val dayOfWeek = obj.getInt("dayOfWeek")
                val slotIndex = obj.getInt("slotIndex")
                lessonEntities += LessonEntity(
                    id = 0,
                    academicYear = obj.optInt("academicYear", importedAcademicYear)
                        .takeIf { it > 0 } ?: importedAcademicYear,
                    timetableTerm = runCatching {
                        TimetableTerm.valueOf(
                            obj.optString("timetableTerm", TimetableTerm.FIRST.name)
                        )
                    }.getOrDefault(TimetableTerm.FIRST),
                    dayOfWeek = dayOfWeek,
                    slotIndex = slotIndex,
                    mode = try {
                        LessonMode.valueOf(obj.optString("mode", "WEEKLY"))
                    } catch (_: Exception) { LessonMode.WEEKLY },
                    weeklySubject = obj.optString("weeklySubject", ""),
                    weeklyTeacher = obj.optString("weeklyTeacher", ""),
                    weeklyLocation = obj.optString("weeklyLocation", "").takeIf { it.isNotEmpty() },
                    aSubject = obj.optString("aSubject", ""),
                    aTeacher = obj.optString("aTeacher", ""),
                    aLocation = obj.optString("aLocation", "").takeIf { it.isNotEmpty() },
                    bSubject = obj.optString("bSubject", ""),
                    bTeacher = obj.optString("bTeacher", ""),
                    bLocation = obj.optString("bLocation", "").takeIf { it.isNotEmpty() },
                    inactiveModeDraftsJson = if (obj.has("inactiveModeDrafts"))
                        InactiveLessonModeDrafts.fromBackup(obj.getJSONArray("inactiveModeDrafts")) else "[]"
                )
            }
        }

        val longBreakEntities = mutableListOf<LongBreakEntity>()
        normalizedRoot.optJSONArray("longBreaks")?.let { arr ->
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                longBreakEntities += LongBreakEntity(
                    id = 0,
                    name = obj.getString("name"),
                    startDate = LocalDate.parse(obj.getString("startDate")),
                    endDate = LocalDate.parse(obj.getString("endDate"))
                )
            }
        }

        val dayTypeEntities = mutableListOf<DayTypeEntity>()
        normalizedRoot.optJSONArray("dayTypes")?.let { arr ->
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                try {
                    dayTypeEntities += DayTypeEntity(
                        date = LocalDate.parse(obj.getString("date")),
                        dayType = DayType.valueOf(obj.getString("dayType")),
                        overrideLessonDayOfWeek = obj.optInt("overrideLessonDayOfWeek", -1).takeIf { it in 1..7 },
                        overrideLessonDayType = obj.optString("overrideLessonDayType", "")
                            .takeIf { it.isNotBlank() }
                            ?.let { DayType.valueOf(it) },
                        holidaySpecialLabel = obj.optString("holidaySpecialLabel", "")
                            .takeIf { it.isNotBlank() }
                            ?.let { HolidaySpecialLabel.valueOf(it) },
                        schoolEventName = obj.optString("schoolEventName", "").takeIf { it.isNotBlank() && it.length <= 1000 },
                        schoolEventKind = obj.optString("schoolEventKind", "").takeIf { it.isNotBlank() && it.length <= 64 }
                    )
                } catch (_: Exception) { }
            }
        }

        val taskEntities = mutableListOf<TaskEntity>()
        val taskLessonReferences = mutableListOf<LessonKey?>()
        normalizedRoot.optJSONArray("tasks")?.let { arr ->
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                val url = obj.submissionUrl()
                val refs = obj.attachmentRefs()
                require(refs.all { verifiedAttachments?.get(it.sha256) == it.size }) { "添付ファイルの実体がありません" }
                try {
                    taskEntities += TaskEntity(
                        id = 0,
                        lessonId = if (obj.has("lessonId") && !obj.isNull("lessonId")) obj.getLong("lessonId") else null,
                        extraLessonId = obj.optString("extraLessonId", "").takeIf { EXTRA_LESSON_ID.matches(it) },
                        subject = obj.optString("subject", ""),
                        teacher = if (obj.has("teacher") && !obj.isNull("teacher")) obj.getString("teacher") else null,
                        title = obj.optString("title", ""),
                        description = if (obj.has("description") && !obj.isNull("description")) obj.getString("description") else null,
                        dueDate = LocalDate.parse(obj.getString("dueDate")),
                        dueHour = obj.optInt("dueHour", 23),
                        dueMinute = obj.optInt("dueMinute", 59),
                        isCompleted = obj.optBoolean("isCompleted", false),
                        completedDate = if (obj.has("completedDate") && !obj.isNull("completedDate")) LocalDate.parse(obj.getString("completedDate")) else null,
                        createdDate = LocalDate.parse(obj.getString("createdDate")),
                        priority = obj.optInt("priority", 0),
                        useTeacherMatching = obj.optBoolean("useTeacherMatching", false),
                        calendarEventId = null,
                        reminderEnabled = obj.optBoolean("reminderEnabled", false),
                        reminderDate = if (obj.has("reminderDate") && !obj.isNull("reminderDate")) LocalDate.parse(obj.getString("reminderDate")) else null,
                        reminderHour = obj.optInt("reminderHour", 20),
                        submissionUrl = url,
                        attachments = refs,
                        reminderMinute = obj.optInt("reminderMinute", 0),
                        reminderCalendarEventId = null
                    )
                    taskLessonReferences += lessonReferenceFromJson(obj.optJSONObject("lessonReference"))
                } catch (e: Exception) { if (verifiedAttachments != null || importVersion >= 33) throw e }
            }
        }

        val planEntities = mutableListOf<PlanEntity>()
        val planLessonReferences = mutableListOf<LessonKey?>()
        normalizedRoot.optJSONArray("plans")?.let { arr ->
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                val url = obj.submissionUrl()
                val refs = obj.attachmentRefs()
                require(refs.all { verifiedAttachments?.get(it.sha256) == it.size }) { "添付ファイルの実体がありません" }
                try {
                    planEntities += PlanEntity(
                        id = 0,
                        lessonId = if (obj.has("lessonId") && !obj.isNull("lessonId")) obj.getLong("lessonId") else null,
                        extraLessonId = obj.optString("extraLessonId", "").takeIf { EXTRA_LESSON_ID.matches(it) },
                        subject = obj.optString("subject", ""),
                        teacher = if (obj.has("teacher") && !obj.isNull("teacher")) obj.getString("teacher") else null,
                        title = obj.optString("title", ""),
                        description = if (obj.has("description") && !obj.isNull("description")) obj.getString("description") else null,
                        dueDate = LocalDate.parse(obj.getString("dueDate")),
                        dueHour = obj.optInt("dueHour", 23),
                        dueMinute = obj.optInt("dueMinute", 59),
                        isCompleted = obj.optBoolean("isCompleted", false),
                        completedDate = if (obj.has("completedDate") && !obj.isNull("completedDate")) LocalDate.parse(obj.getString("completedDate")) else null,
                        createdDate = LocalDate.parse(obj.getString("createdDate")),
                        priority = obj.optInt("priority", 0),
                        useTeacherMatching = obj.optBoolean("useTeacherMatching", false),
                        calendarEventId = null,
                        reminderEnabled = obj.optBoolean("reminderEnabled", false),
                        reminderDate = if (obj.has("reminderDate") && !obj.isNull("reminderDate")) LocalDate.parse(obj.getString("reminderDate")) else null,
                        reminderHour = obj.optInt("reminderHour", 20),
                        submissionUrl = url,
                        attachments = refs,
                        reminderMinute = obj.optInt("reminderMinute", 0),
                        reminderCalendarEventId = null
                    )
                    planLessonReferences += lessonReferenceFromJson(obj.optJSONObject("lessonReference"))
                } catch (e: Exception) { if (verifiedAttachments != null || importVersion >= 33) throw e }
            }
        }

        val cancelledLessonEntities = mutableListOf<CancelledLessonEntity>()
        normalizedRoot.optJSONArray("cancelledLessons")?.let { arr ->
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                try {
                    val date = LocalDate.parse(obj.getString("date"))
                    val slotIndex = obj.getInt("slotIndex")
                    if (slotIndex < 0) continue
                    cancelledLessonEntities += CancelledLessonEntity(
                        date = date,
                        slotIndex = slotIndex,
                        createdAt = obj.optLong("createdAt", System.currentTimeMillis())
                    )
                } catch (_: Exception) { }
            }
        }

        val changedLessonEntities = mutableListOf<ChangedLessonEntity>()
        normalizedRoot.optJSONArray("changedLessons")?.let { arr ->
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                try {
                    val date = LocalDate.parse(obj.getString("date"))
                    val slotIndex = obj.getInt("slotIndex")
                    val subject = obj.optString("subject", "").trim()
                    if (slotIndex < 0 || subject.isBlank()) continue
                    changedLessonEntities += ChangedLessonEntity(
                        date = date,
                        slotIndex = slotIndex,
                        subject = subject,
                        teacher = obj.optString("teacher", "").trim(),
                        location = obj.optString("location", "").takeIf { it.isNotEmpty() },
                        createdAt = obj.optLong("createdAt", System.currentTimeMillis())
                    )
                } catch (_: Exception) { }
            }
        }

        val lessonNoteEntities = mutableListOf<LessonNoteEntity>()
        normalizedRoot.optJSONArray("lessonNotes")?.let { arr ->
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                try {
                    val date = LocalDate.parse(obj.getString("date"))
                    val slotIndex = obj.getInt("slotIndex")
                    val text = obj.optString("text", "").trim()
                    if (slotIndex < 0 || text.isBlank()) continue
                    lessonNoteEntities += LessonNoteEntity(
                        date = date,
                        slotIndex = slotIndex,
                        text = text,
                        updatedAt = obj.optLong("updatedAt", System.currentTimeMillis())
                    )
                } catch (_: Exception) { }
            }
        }

        val examDayScheduleEntities = mutableListOf<ExamDayScheduleEntity>()
        normalizedRoot.optJSONArray("examDaySchedules")?.let { arr ->
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val date = runCatching { LocalDate.parse(obj.optString("date")) }.getOrNull() ?: continue
                examDayScheduleEntities += ExamDayScheduleEntity(
                    date = date,
                    arrivalHour = obj.optInt("arrivalHour", 8).coerceIn(0, 23),
                    arrivalMinute = obj.optInt("arrivalMinute", 30).coerceIn(0, 59),
                    examName = obj.optString("examName", "").trim(),
                    updatedAt = obj.optLong("updatedAt", System.currentTimeMillis())
                )
            }
        }

        val examLessonEntities = mutableListOf<ExamLessonEntity>()
        normalizedRoot.optJSONArray("examLessons")?.let { arr ->
            for (i in 0 until arr.length()) {
                examLessonFromJson(arr.optJSONObject(i))?.let(examLessonEntities::add)
            }
        }

        val lessonNotificationExclusionEntities = mutableListOf<LessonNotificationExclusionEntity>()
        normalizedRoot.optJSONArray("lessonNotificationExclusions")?.let { arr ->
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val subject = obj.optString("subject", "").trim()
                if (subject.isBlank()) continue
                lessonNotificationExclusionEntities += LessonNotificationExclusionEntity(
                    subject = subject,
                    teacher = obj.optString("teacher", "").trim().takeIf { it.isNotBlank() },
                    matchTeacher = obj.optBoolean("matchTeacher", false),
                    createdAt = obj.optLong("createdAt", System.currentTimeMillis())
                )
            }
        }

        if (importVersion >= 33) {
            for ((key, rows) in listOf(
                "dayTypes" to dayTypeEntities, "cancelledLessons" to cancelledLessonEntities,
                "changedLessons" to changedLessonEntities, "lessonNotes" to lessonNoteEntities,
                "examDaySchedules" to examDayScheduleEntities, "examLessons" to examLessonEntities,
                "lessonNotificationExclusions" to lessonNotificationExclusionEntities
            )) require(normalizedRoot.getJSONArray(key).length() == rows.size)
            require(lessonEntities.distinctBy { it.lessonKey() }.size == lessonEntities.size)
        }
        db.withTransaction {
            if (verifiedAttachments != null) {
                repository.verifyAttachmentFiles(taskEntities.flatMap { it.attachments } + planEntities.flatMap { it.attachments })
            }
            if (vacationBackup != null) {
                dao.deleteAllSchoolVacations()
                if (vacationBackup.isNotEmpty()) dao.upsertSchoolVacations(vacationBackup)
            }
            settingsEntity?.let { dao.upsertSettings(it) }
            extraLessonBackup?.let { lessons ->
                dao.deleteAllSktjfExtraLessons()
                if (lessons.isNotEmpty()) dao.upsertSktjfExtraLessons(lessons)
            }
            selectionGroupBackup?.let { groups ->
                dao.deleteAllSktjfSelectionGroups()
                if (groups.isNotEmpty()) dao.upsertSktjfSelectionGroups(groups)
            }
            if (sourceStateBackup != null) {
                dao.deleteAllSktjfSourceStates()
                if (sourceStateBackup.isNotEmpty()) dao.upsertSktjfSourceStates(sourceStateBackup)
            } else {
                // Older backups have no source metadata. Preserve it but require a fresh linkage.
                dao.requireSktjfRelinking()
            }
            modeProfileBackup?.let { backup ->
                dao.deleteUsageMode()
                backup.mode?.let { dao.upsertUsageMode(it) }
                dao.deleteAllNittcProfiles()
                if (backup.profiles.isNotEmpty()) dao.upsertNittcProfiles(backup.profiles)
            }
            yearTransitionBackup?.let { transitions ->
                dao.deleteAllNittcYearTransitions()
                if (transitions.isNotEmpty()) dao.upsertNittcYearTransitions(transitions)
            }

            dao.deleteAllLessons()
            if (lessonEntities.isNotEmpty()) {
                lessonEntities.forEach { dao.upsertLesson(it) }
            }
            repository.ensureLessonRows()
            val importedLessonKeys = lessonEntities.map { it.lessonKey() }.toSet()
            val restoredLessonsByKey = dao.getLessonsOnce().filter { it.lessonKey() in importedLessonKeys }.associateBy { it.lessonKey() }

            dao.deleteAllLongBreaks()
            if (longBreakEntities.isNotEmpty()) {
                longBreakEntities.forEach { dao.upsertLongBreak(it) }
            }

            dao.deleteAllDayTypes()
            dao.invalidateAllSchoolCalendars()
            if (dayTypeEntities.isNotEmpty()) dao.upsertDayTypes(dayTypeEntities)

            val records = mutableListOf<SyncRecord>()
            val previousRecords = recordDatasets.flatMap { dao.syncRecords(it) }
            dao.clearSyncRecords()
            dao.deleteAllTasks()
            taskEntities.forEachIndexed { index, task ->
                val row = normalizedRoot.getJSONArray("tasks").getJSONObject(index)
                val id = dao.upsertTask(task.copy(lessonId = taskLessonReferences[index]?.let { restoredLessonsByKey[it]?.id },
                    updatedAt = row.optLong("updatedAt")))
                if (importVersion >= 33) records += row.asRecord("tasks", id)
            }
            dao.deleteAllPlans()
            planEntities.forEachIndexed { index, plan ->
                val row = normalizedRoot.getJSONArray("plans").getJSONObject(index)
                val id = dao.upsertPlan(plan.copy(lessonId = planLessonReferences[index]?.let { restoredLessonsByKey[it]?.id },
                    updatedAt = row.optLong("updatedAt")))
                if (importVersion >= 33) records += row.asRecord("plans", id)
            }
            if (importVersion >= 33) {
                for (key in recordDatasets) {
                    val deleted = normalizedRoot.getJSONArray("${key}Deleted")
                    for (i in 0 until deleted.length()) records += deleted.getJSONObject(i).asRecord(key, null)
                }
                require(records.distinctBy { it.dataset to it.uuid }.size == records.size)
                dao.upsertSyncRecords(restoredRecords(previousRecords, records))
            } else {
                recordDatasets.forEach { seedLegacyRecords(db.openHelper.writableDatabase, it, previousRecords) }
                dao.upsertSyncRecords(previousRecords.filter { it.rowId == null })
            }

            for (key in recordDatasets) dao.resetRecordBasis(key, if (importVersion >= 33) RESTORED else UNBASED)

            dao.deleteAllCancelledLessons()
            if (cancelledLessonEntities.isNotEmpty()) {
                cancelledLessonEntities.forEach { dao.upsertCancelledLesson(it) }
            }

            dao.deleteAllChangedLessons()
            if (changedLessonEntities.isNotEmpty()) {
                changedLessonEntities.forEach { dao.upsertChangedLesson(it) }
            }

            dao.deleteAllLessonNotes()
            if (lessonNoteEntities.isNotEmpty()) {
                lessonNoteEntities.forEach { dao.upsertLessonNote(it) }
            }

            dao.deleteAllExamLessons()
            dao.deleteAllExamDaySchedules()
            if (examDayScheduleEntities.isNotEmpty()) {
                examDayScheduleEntities.forEach { dao.upsertExamDaySchedule(it) }
            }
            if (examLessonEntities.isNotEmpty()) {
                dao.upsertExamLessons(examLessonEntities)
            }

            dao.deleteAllLessonNotificationExclusions()
            if (lessonNotificationExclusionEntities.isNotEmpty()) {
                lessonNotificationExclusionEntities.forEach { dao.upsertLessonNotificationExclusion(it) }
            }

            repository.syncDayTypes()
            repository.touchSyncDatasetMeta(
                DATASET_LESSONS,
                DATASET_LONG_BREAKS,
                DATASET_DAY_TYPES,
                DATASET_TASKS,
                DATASET_PLANS,
                DATASET_CANCELLED_LESSONS,
                DATASET_CHANGED_LESSONS,
                DATASET_LESSON_NOTES,
                DATASET_EXAM_TIMETABLES
            )
            repository.refreshAcademicYear()
        }
    }

    private fun lessonReferenceToJson(lesson: LessonEntity): org.json.JSONObject = org.json.JSONObject()
        .put("academicYear", lesson.academicYear).put("term", lesson.timetableTerm.name)
        .put("dayOfWeek", lesson.dayOfWeek).put("slotIndex", lesson.slotIndex)

    private fun lessonReferenceFromJson(value: org.json.JSONObject?): LessonKey? {
        value ?: return null
        return runCatching {
            val year = value.getInt("academicYear")
            val term = TimetableTerm.valueOf(value.getString("term"))
            val day = value.getInt("dayOfWeek")
            val slot = value.getInt("slotIndex")
            require(year in 1900..9998 && day in 1..7 && slot in 0..11)
            LessonKey(year, term, day, slot)
        }.getOrNull()
    }

    private fun examLessonToJson(lesson: ExamLessonEntity): org.json.JSONObject {
        return org.json.JSONObject().also { obj ->
            obj.put("date", lesson.date.toString())
            obj.put("slotIndex", lesson.slotIndex)
            obj.put("startHour", lesson.startHour)
            obj.put("startMinute", lesson.startMinute)
            obj.put("endHour", lesson.endHour)
            obj.put("endMinute", lesson.endMinute)
            obj.put("subject", lesson.subject)
            obj.put("teacher", lesson.teacher)
            obj.put("location", lesson.location)
            obj.put("memo", lesson.memo)
            obj.put("updatedAt", lesson.updatedAt)
        }
    }

    private fun examLessonFromJson(obj: org.json.JSONObject?): ExamLessonEntity? {
        obj ?: return null
        val date = runCatching { LocalDate.parse(obj.optString("date")) }.getOrNull() ?: return null
        val slotIndex = obj.optInt("slotIndex", -1)
        if (slotIndex !in 0..11) return null
        val startHour = obj.optInt("startHour", 8).coerceIn(0, 23)
        val startMinute = obj.optInt("startMinute", 50).coerceIn(0, 59)
        val endHour = obj.optInt("endHour", 9).coerceIn(0, 23)
        val endMinute = obj.optInt("endMinute", 40).coerceIn(0, 59)
        if (endHour * 60 + endMinute <= startHour * 60 + startMinute) return null
        return ExamLessonEntity(
            date = date,
            slotIndex = slotIndex,
            startHour = startHour,
            startMinute = startMinute,
            endHour = endHour,
            endMinute = endMinute,
            subject = obj.optString("subject", "").trim(),
            teacher = obj.optString("teacher", "").trim(),
            location = obj.optString("location", "").trim(),
            memo = obj.optString("memo", "").trim(),
            updatedAt = obj.optLong("updatedAt", System.currentTimeMillis())
        )
    }

    private fun normalizeImportRoot(root: org.json.JSONObject, importVersion: Int): org.json.JSONObject {
        val normalized = org.json.JSONObject(root.toString())
        if (importVersion == 1) {
            normalizeV1ToV2InPlace(normalized)
        }
        normalized.optJSONObject("settings")?.let { settings ->
            if (!settings.has("periodLabelStyle")) {
                settings.put(
                    "periodLabelStyle",
                    if (settings.optBoolean("useKosenMode", true)) {
                        PeriodLabelStyle.PAIR_KOSHI.name
                    } else {
                        PeriodLabelStyle.SINGLE_KOSHI.name
                    }
                )
            }
        }
        normalized.put("version", CURRENT_EXPORT_VERSION)
        normalized.put("schema", "nittc-scheduler")
        return normalized
    }

    private fun normalizeV1ToV2InPlace(root: org.json.JSONObject) {
        root.optJSONObject("settings")?.let { s ->
            if (!s.has("useDrawerNavigation") && s.has("useHamburgerNavigation")) {
                s.put("useDrawerNavigation", s.optBoolean("useHamburgerNavigation", false))
            }
            if (!s.has("addTasksToCalendar")) {
                s.put("addTasksToCalendar", false)
            }
            if (!s.has("showCurrentTimeMarker")) {
                s.put("showCurrentTimeMarker", false)
            }
            if (!s.has("unifyTaskPlanView")) {
                s.put("unifyTaskPlanView", false)
            }
            if (!s.has("showWeekdayOnDates")) {
                s.put("showWeekdayOnDates", false)
            }
            if (!s.has("useAdvancedTimeSettingsUi")) {
                s.put("useAdvancedTimeSettingsUi", false)
            }
            s.put("enableLessonNotes", true)
            if (!s.has("lessonStartNotificationEnabled")) {
                s.put("lessonStartNotificationEnabled", false)
            }
            if (!s.has("lessonStartNotificationMinutesBefore")) {
                s.put("lessonStartNotificationMinutesBefore", 10)
            }
            if (!s.has("lessonStartNotificationLiveUpdatesEnabled")) {
                s.put("lessonStartNotificationLiveUpdatesEnabled", true)
            }
            if (!s.has("lessonStartNotificationProgressCountsDown")) {
                s.put("lessonStartNotificationProgressCountsDown", false)
            }
            if (!s.has("lessonStartNotificationLiveUpdateEarlyMinutes")) {
                s.put("lessonStartNotificationLiveUpdateEarlyMinutes", 0)
            }
            if (!s.has("lessonStartNotificationChipMode")) {
                s.put("lessonStartNotificationChipMode", LessonStartNotificationChipMode.MINUTE_TEXT.name)
            }
            if (!s.has("syncLessonsToCalendar")) {
                s.put("syncLessonsToCalendar", false)
            }
        }

        root.optJSONArray("lessons")?.let { arr ->
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                if (!obj.has("mode") && obj.has("alternationMode")) {
                    obj.put("mode", obj.optString("alternationMode", "WEEKLY"))
                }
            }
        }

        root.optJSONArray("tasks")?.let { arr ->
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue

                if (!obj.has("isCompleted") && obj.has("completed")) {
                    obj.put("isCompleted", obj.optBoolean("completed", false))
                }

                if (!obj.has("dueDate") && obj.has("deadlineDate")) {
                    obj.put("dueDate", obj.optString("deadlineDate", ""))
                }
                if (!obj.has("dueHour") && obj.has("deadlineHour")) {
                    obj.put("dueHour", obj.optInt("deadlineHour", 23))
                }
                if (!obj.has("dueMinute") && obj.has("deadlineMinute")) {
                    obj.put("dueMinute", obj.optInt("deadlineMinute", 59))
                }

                if (!obj.has("useTeacherMatching")) {
                    obj.put("useTeacherMatching", false)
                }
                if (!obj.has("reminderEnabled")) {
                    obj.put("reminderEnabled", false)
                }
                if (!obj.has("reminderHour")) {
                    obj.put("reminderHour", 20)
                }
                if (!obj.has("reminderMinute")) {
                    obj.put("reminderMinute", 0)
                }
            }
        }

        if (!root.has("plans")) {
            root.put("plans", org.json.JSONArray())
        }
        if (!root.has("lessonNotificationExclusions")) {
            root.put("lessonNotificationExclusions", org.json.JSONArray())
        }
    }
}
