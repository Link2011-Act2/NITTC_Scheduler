package jp.linkserver.nittcsc.reminder

import android.content.Context
import androidx.work.WorkerParameters
import jp.linkserver.nittcsc.R
import jp.linkserver.nittcsc.data.TaskEntity

internal class TaskReminderWorker(context: Context, params: WorkerParameters) :
    ItemReminderWorker(context, params, TaskReminderWorker) {
    companion object : ItemReminderScheduler(
        isPlan = false,
        titleResource = R.string.task_reminder_notification_title,
        manualBodyResource = R.string.task_reminder_notification_body,
        channelNameResource = R.string.task_reminder_channel_name,
        channelDescriptionResource = R.string.task_reminder_channel_desc
    ) {
        suspend fun syncTaskReminder(context: Context, task: TaskEntity) = syncItem(context, task.id)
    }
}
