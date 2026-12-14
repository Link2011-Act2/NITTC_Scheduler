package jp.linkserver.nittcsc.reminder

import jp.linkserver.nittcsc.BuildConfig
import android.content.Context
import android.util.Log
import jp.linkserver.nittcsc.data.AppDatabase
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.onEach

internal enum class ReminderTarget { TASKS, PLANS, LESSONS }

/** debounceは最後のイベントだけを渡すため、その間に変更された対象をまとめる。 */
internal class PendingReminderRefresh {
    private val targets = mutableSetOf<ReminderTarget>()

    @Synchronized
    fun add(tables: Set<String>) {
        for (table in tables) {
            when (table) {
                "tasks" -> targets.add(ReminderTarget.TASKS)
                "plans" -> targets.add(ReminderTarget.PLANS)
                "lesson_notification_exclusions" -> targets.add(ReminderTarget.LESSONS)
                else -> targets.addAll(ReminderTarget.entries)
            }
        }
    }

    @Synchronized
    fun refreshAll() { targets.addAll(ReminderTarget.entries) }

    @Synchronized
    fun take(): Set<ReminderTarget> = targets.toSet().also { targets.clear() }
}

/** UIの生存期間やデザイン切替に依存せず、インポート・同期を含むDB変更を監視する。 */
object NotificationScheduleCoordinator {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @OptIn(FlowPreview::class)
    fun start(context: Context) {
        if (BuildConfig.LEGACY) return
        val appContext = context.applicationContext
        scope.launch {
            val pending = PendingReminderRefresh()
            AppDatabase.getInstance(appContext).invalidationTracker.createFlow(
                "settings", "tasks", "plans", "lessons", "sktjf_extra_lessons", "sktjf_source_state", "sktjf_selection_groups", "usage_mode", "nittc_profiles", "day_types", "cancelled_lessons", "changed_lessons",
                "exam_day_schedules", "exam_lessons", "school_vacations", "long_breaks", "lesson_notification_exclusions"
            ).onEach { pending.add(it) }.debounce(300).collect {
                val targets = pending.take()
                if (targets.isNotEmpty() && !refresh(appContext, targets)) {
                    // 次のDB更新時に失敗した対象も再確認する。
                    pending.refreshAll()
                }
            }
        }
    }

    suspend fun refresh(context: Context) {
        if (BuildConfig.LEGACY) return
        refresh(context.applicationContext, ReminderTarget.entries)
    }

    private suspend fun refresh(context: Context, targets: Collection<ReminderTarget>): Boolean = withContext(Dispatchers.IO) {
        try {
            if (ReminderTarget.TASKS in targets) TaskReminderWorker.rescheduleAll(context)
            if (ReminderTarget.PLANS in targets) PlanReminderWorker.rescheduleAll(context)
            if (ReminderTarget.LESSONS in targets) LessonStartNotificationWorker.rescheduleAll(context)
            true
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Log.e("NotificationSchedule", "Cannot refresh notification schedules", error)
            false
        }
    }
}
