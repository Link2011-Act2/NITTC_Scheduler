package jp.linkserver.nittcsc.reminder

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import jp.linkserver.nittcsc.MainActivity
import jp.linkserver.nittcsc.R
import jp.linkserver.nittcsc.data.AppDatabase
import jp.linkserver.nittcsc.data.EffectiveSchoolSchedule
import jp.linkserver.nittcsc.data.ReminderItem
import jp.linkserver.nittcsc.data.taskReminderTimes
import jp.linkserver.nittcsc.logic.TaskReminderKind
import jp.linkserver.nittcsc.logic.reminderIsDue
import kotlinx.coroutines.sync.withLock
import java.time.LocalDateTime

internal abstract class ItemReminderWorker(
    appContext: Context,
    params: WorkerParameters,
    private val reminders: ItemReminderScheduler
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val itemId = inputData.getLong(reminders.idKey, 0L)
        if (itemId <= 0L) return Result.success()

        val kind = runCatching { TaskReminderKind.valueOf(inputData.getString(KEY_KIND).orEmpty()) }
            .getOrDefault(TaskReminderKind.MANUAL)
        val expected = inputData.getString(KEY_TRIGGER)?.let { runCatching { LocalDateTime.parse(it) }.getOrNull() }
        if (expected == null && kind != TaskReminderKind.MANUAL) return Result.success()
        reminders.mutex.withLock {
            val dao = AppDatabase.getInstance(applicationContext).schedulerDao()
            val item = reminders.loadItem(dao, itemId) ?: return Result.success()
            if (item.isCompleted) return Result.success()
            val schedule = EffectiveSchoolSchedule.load(dao) ?: return Result.success()
            val current = taskReminderTimes(item, schedule)[kind] ?: return Result.success()
            if (!reminderIsDue(expected ?: current, current, LocalDateTime.now()) ||
                !applicationContext.canPostAppNotifications()) return Result.success()
            val preferences = applicationContext.getSharedPreferences(reminders.preferencesName, Context.MODE_PRIVATE)
            val deliveryKey = "delivered:${reminders.workName(itemId, kind)}"

            createNotificationChannel()

            val openAppIntent = Intent(applicationContext, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val openAppPendingIntent = PendingIntent.getActivity(
                applicationContext,
                item.id.toInt(),
                openAppIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val notification = NotificationCompat.Builder(applicationContext, reminders.channelId)
                .setSmallIcon(R.drawable.ic_notification_assignment)
                .setContentTitle(applicationContext.getString(reminders.titleResource))
                .setContentText(
                    applicationContext.getString(
                        bodyResource(kind),
                        item.title
                    )
                )
                .setStyle(
                    NotificationCompat.BigTextStyle().bigText(
                        buildReminderBody(item, kind)
                    )
                )
                .setPriority(NotificationCompat.PRIORITY_MAX)
                .setCategory(NotificationCompat.CATEGORY_REMINDER)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setAutoCancel(true)
                .setContentIntent(openAppPendingIntent)
                .build()

            // Alarmとフォールバックが同時に動いても、永続化した配信記録を同じロックで確認する。
            reminders.deliveryGate.deliverOnce(current.toString(),
                { preferences.getString(deliveryKey, null) },
                { preferences.edit().putString(deliveryKey, it).commit() }) {
                NotificationManagerCompat.from(applicationContext).notifyIfAllowed(
                    applicationContext, reminders.workName(itemId, kind), 0, notification)
            }
        }
        return Result.success()
    }

    private fun bodyResource(kind: TaskReminderKind): Int = when (kind) {
        TaskReminderKind.MANUAL -> reminders.manualBodyResource
        TaskReminderKind.DAY_BEFORE -> R.string.task_auto_reminder_tomorrow
        TaskReminderKind.DUE_MORNING -> R.string.task_auto_reminder_today
        TaskReminderKind.DEADLINE -> R.string.task_reminder_deadline
    }

    private fun buildReminderBody(item: ReminderItem, kind: TaskReminderKind): String {
        val dueText = applicationContext.getString(
            R.string.task_reminder_due_summary,
            item.dueDate.toString(),
            String.format("%02d:%02d", item.dueHour, item.dueMinute)
        )
        return buildString {
            append(applicationContext.getString(bodyResource(kind), item.title))
            if (item.subject.isNotBlank()) {
                append("\n")
                append(applicationContext.getString(R.string.task_reminder_subject_summary, item.subject))
            }
            append("\n")
            append(dueText)
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = applicationContext.getSystemService(NotificationManager::class.java)
        val channel = NotificationChannel(
            reminders.channelId,
            applicationContext.getString(reminders.channelNameResource),
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = applicationContext.getString(reminders.channelDescriptionResource)
            lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
            enableVibration(true)
        }
        manager.createNotificationChannel(channel)
    }
}
