package jp.linkserver.nittcsc.data

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import jp.linkserver.nittcsc.BuildConfig
import jp.linkserver.nittcsc.calendar.TaskCalendarSync
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** 同期相手のイベントIDは使用せず、この端末で連携済みの行だけを反映する。 */
internal class SyncCalendarChanges {
    val tasks = mutableListOf<TaskEntity>()
    val plans = mutableListOf<PlanEntity>()
    val removed = mutableSetOf<Long>()

    fun deleted(deadline: Long?, reminder: Long?) {
        deadline?.let(removed::add)
        reminder?.let(removed::add)
    }

    suspend fun applyAfterCommit(context: Context, repository: SchedulerRepository) {
        if (BuildConfig.LEGACY || (removed.isEmpty() && tasks.isEmpty() && plans.isEmpty())) return
        if (context.checkSelfPermission(Manifest.permission.READ_CALENDAR) != PackageManager.PERMISSION_GRANTED ||
            context.checkSelfPermission(Manifest.permission.WRITE_CALENDAR) != PackageManager.PERMISSION_GRANTED) return
        withContext(Dispatchers.IO) {
            val calendar = TaskCalendarSync(context)
            removed.forEach { calendar.deleteTaskEvent(it) }
            for (task in tasks) {
                if (repository.getTaskById(task.id) != task) continue
                val synced = calendar.syncTask(task)
                if (synced != task) repository.saveTaskCalendarIds(synced)
            }
            for (plan in plans) {
                if (repository.getPlanById(plan.id) != plan) continue
                val synced = calendar.syncPlan(plan)
                if (synced != plan) repository.savePlanCalendarIds(synced)
            }
        }
    }
}
