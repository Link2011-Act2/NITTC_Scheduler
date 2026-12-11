package jp.linkserver.nittcsc.reminder

import android.content.Context
import androidx.work.WorkerParameters
import jp.linkserver.nittcsc.R
import jp.linkserver.nittcsc.data.PlanEntity

internal class PlanReminderWorker(context: Context, params: WorkerParameters) :
    ItemReminderWorker(context, params, PlanReminderWorker) {
    companion object : ItemReminderScheduler(
        isPlan = true,
        titleResource = R.string.plan_reminder_notification_title,
        manualBodyResource = R.string.plan_reminder_notification_body,
        channelNameResource = R.string.plan_reminder_channel_name,
        channelDescriptionResource = R.string.plan_reminder_channel_desc
    ) {
        suspend fun syncPlanReminder(context: Context, plan: PlanEntity) = syncItem(context, plan.id)
    }
}
