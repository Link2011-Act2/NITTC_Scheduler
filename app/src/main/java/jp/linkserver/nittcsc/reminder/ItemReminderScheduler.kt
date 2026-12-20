package jp.linkserver.nittcsc.reminder

import jp.linkserver.nittcsc.BuildConfig
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationManagerCompat
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequest
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkManager
import jp.linkserver.nittcsc.data.AppDatabase
import jp.linkserver.nittcsc.data.EffectiveSchoolSchedule
import jp.linkserver.nittcsc.data.ReminderItem
import jp.linkserver.nittcsc.data.SchedulerDao
import jp.linkserver.nittcsc.data.taskReminderTimes
import jp.linkserver.nittcsc.logic.ReminderDeliveryGate
import jp.linkserver.nittcsc.logic.TaskReminderKind
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.time.Duration
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeUnit

internal const val KEY_KIND = "reminder_kind"
internal const val KEY_TRIGGER = "trigger_at"

internal open class ItemReminderScheduler(
    private val isPlan: Boolean,
    val titleResource: Int,
    val manualBodyResource: Int,
    val channelNameResource: Int,
    val channelDescriptionResource: Int
) {
    private val prefix = if (isPlan) "plan" else "task"
    internal val idKey = "${prefix}_id"
    internal val channelId = "${prefix}_reminders"
    internal val preferencesName = "${prefix}_reminder_schedule_v2"
    internal val mutex = Mutex()
    internal val deliveryGate = ReminderDeliveryGate()
    private val workerClass = if (isPlan) PlanReminderWorker::class.java else TaskReminderWorker::class.java
    private val receiverClass = if (isPlan) PlanReminderAlarmReceiver::class.java else TaskReminderAlarmReceiver::class.java

    internal suspend fun loadItem(dao: SchedulerDao, id: Long): ReminderItem? =
        if (isPlan) dao.getPlanById(id) else dao.getTaskById(id)

    private fun requestCode(id: Long): Int = (id % Int.MAX_VALUE).toInt() + if (isPlan) 20_000 else 0

    internal fun workName(id: Long, kind: TaskReminderKind): String =
        if (kind == TaskReminderKind.MANUAL) "${prefix}_reminder_$id" else "${prefix}_reminder_${kind.name}_$id"

    fun cancel(context: Context, itemId: Long) {
        cancelItem(context, itemId, checkWork = false)
    }

    private fun cancelItem(context: Context, itemId: Long, checkWork: Boolean) {
        cancelReminders(context.applicationContext, itemId, checkWork = checkWork)
        NotificationManagerCompat.from(context).cancel(requestCode(itemId))
    }

    private fun cancelReminders(context: Context, itemId: Long, checkWork: Boolean = false) {
        TaskReminderKind.entries.forEach { cancelKind(context, itemId, it, checkWork = checkWork) }
    }

    // 空振りの cancel / KEEP でも WorkManager は他の予約を再走査する。
    // IO 上で実際の予約を確認し、照会できなければ従来の登録・取消処理に任せる。
    private fun WorkManager.hasActiveWork(name: String): Boolean? = try {
        getWorkInfosForUniqueWork(name).get().any { !it.state.isFinished }
    } catch (_: ExecutionException) {
        null
    }

    private fun cancelKind(
        context: Context,
        itemId: Long,
        kind: TaskReminderKind,
        clearNotification: Boolean = true,
        checkWork: Boolean = false
    ) {
        val manager = WorkManager.getInstance(context)
        val name = workName(itemId, kind)
        if (!checkWork || manager.hasActiveWork(name) != false) manager.cancelUniqueWork(name)
        val delivery = name + "_delivery"
        if (!checkWork || manager.hasActiveWork(delivery) != false) manager.cancelUniqueWork(delivery)
        ExactReminderAlarmScheduler.cancel(context, alarmPendingIntent(context, itemId, kind, null))
        if (clearNotification) NotificationManagerCompat.from(context).cancel(name, 0)
    }

    protected suspend fun syncItem(context: Context, itemId: Long) = withContext(Dispatchers.IO) {
        if (BuildConfig.LEGACY) return@withContext
        mutex.withLock {
            val appContext = context.applicationContext
            val dao = AppDatabase.getInstance(appContext).schedulerDao()
            val settings = dao.getSettings() ?: return@withLock
            // UIが保存前のデータを渡しても、常に確定済みのDBを正とする。
            val saved = loadItem(dao, itemId)
            when {
                saved == null -> cancel(appContext, itemId)
                saved.isCompleted -> cancelReminders(appContext, itemId)
                else -> sync(appContext, saved, EffectiveSchoolSchedule.load(dao, settings))
            }
        }
    }

    private fun sync(context: Context, item: ReminderItem, schedule: EffectiveSchoolSchedule, forceWorkUpdate: Boolean = false) {
        val times = taskReminderTimes(item, schedule)
        val now = LocalDateTime.now()
        val preferences = context.getSharedPreferences(preferencesName, Context.MODE_PRIVATE)
        TaskReminderKind.entries.forEach { kind ->
            val at = times[kind]
            if (at == null) {
                cancelKind(context, item.id, kind, checkWork = true)
                return@forEach
            }
            val key = "scheduled:${workName(item.id, kind)}"
            if (!at.isAfter(now)) {
                // Alarm受信でプロセスが起動した際、配信中Workerと1分後のフォールバックを消さない。
                if (!now.isBefore(at.plusMinutes(15))) {
                    cancelKind(context, item.id, kind, clearNotification = false, checkWork = true)
                }
                return@forEach
            }
            val exact = ExactReminderAlarmScheduler.schedule(context, at,
                alarmPendingIntent(context, item.id, kind, at))
            val signature = "$at|${ZoneId.systemDefault()}|$exact"
            val unchanged = !forceWorkUpdate && preferences.getString(key, null) == signature
            val manager = WorkManager.getInstance(context)
            val name = workName(item.id, kind)
            if (unchanged && manager.hasActiveWork(name) == true) return@forEach
            val fallback = if (exact) at.plusMinutes(1) else at
            val data = reminderData(item.id, kind, at)
            val request = OneTimeWorkRequest.Builder(workerClass).setInputData(data)
                .setInitialDelay(Duration.between(now, fallback).toMillis().coerceAtLeast(0), TimeUnit.MILLISECONDS)
                .build()
            val policy = if (unchanged) ExistingWorkPolicy.KEEP else ExistingWorkPolicy.REPLACE
            manager.enqueueUniqueWork(name, policy, request)
            preferences.edit().putString(key, signature).apply()
        }
    }

    suspend fun rescheduleAll(context: Context, forceWorkUpdate: Boolean = false) = withContext(Dispatchers.IO) {
        if (BuildConfig.LEGACY) return@withContext
        mutex.withLock {
            val appContext = context.applicationContext
            val dao = AppDatabase.getInstance(appContext).schedulerDao()
            val settings = dao.getSettings() ?: return@withLock
            val items = if (isPlan) dao.getPlansOnce() else dao.getTasksOnce()
            val preferences = appContext.getSharedPreferences(preferencesName, Context.MODE_PRIVATE)
            val ids = items.map { it.id.toString() }.toSet()
            (preferences.getStringSet("scheduled_ids", emptySet()).orEmpty() - ids).forEach {
                it.toLongOrNull()?.let { id -> cancelItem(appContext, id, checkWork = true) }
            }
            val schedule = if (items.any { !it.isCompleted }) EffectiveSchoolSchedule.load(dao, settings) else null
            for (item in items) {
                if (item.isCompleted) cancelReminders(appContext, item.id, checkWork = true)
                else sync(appContext, item, requireNotNull(schedule), forceWorkUpdate)
            }
            preferences.edit().putStringSet("scheduled_ids", ids).apply()
        }
    }

    fun enqueueNow(context: Context, itemId: Long, kind: TaskReminderKind, at: String?) {
        if (BuildConfig.LEGACY) return
        val trigger = at?.let { runCatching { LocalDateTime.parse(it) }.getOrNull() }
        if (trigger == null && kind != TaskReminderKind.MANUAL) return
        val builder = OneTimeWorkRequest.Builder(workerClass)
            .setInputData(if (trigger != null) reminderData(itemId, kind, trigger) else
                Data.Builder().putLong(idKey, itemId).putString(KEY_KIND, kind.name).build())
        // Android 11以前はexpedited実行に別途ForegroundInfoが必要。
        if (Build.VERSION.SDK_INT >= 31) builder.setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
        WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
            workName(itemId, kind) + "_delivery", ExistingWorkPolicy.KEEP, builder.build())
    }

    private fun reminderData(itemId: Long, kind: TaskReminderKind, at: LocalDateTime): Data = Data.Builder()
        .putLong(idKey, itemId).putString(KEY_KIND, kind.name).putString(KEY_TRIGGER, at.toString()).build()

    private fun alarmPendingIntent(context: Context, itemId: Long, kind: TaskReminderKind, at: LocalDateTime?): PendingIntent {
        val intent = Intent(context, receiverClass).apply {
            val base = "nittcsc://$prefix-reminder/$itemId"
            data = Uri.parse(if (kind == TaskReminderKind.MANUAL) base else "$base/${kind.name}")
            putExtra(idKey, itemId)
            putExtra(KEY_KIND, kind.name)
            putExtra(KEY_TRIGGER, at?.toString())
        }
        return PendingIntent.getBroadcast(context, requestCode(itemId), intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }
}
