package jp.linkserver.nittcsc.widget

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.core.content.edit
import jp.linkserver.nittcsc.reminder.LessonStartNotificationWorker
import jp.linkserver.nittcsc.reminder.PlanReminderWorker
import jp.linkserver.nittcsc.reminder.TaskReminderWorker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

internal fun shouldReplaceReminderWork(action: String?, bootCount: Int, lastBoot: Int): Boolean =
    when (action) {
        Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED -> true
        Intent.ACTION_BOOT_COMPLETED -> bootCount < 0 || bootCount != lastBoot
        else -> false
    }

/**
 * 端末起動完了・日付変更・時刻変更を受信してウィジェットを更新するレシーバー。
 * BOOT_COMPLETED はマニフェストに登録。
 */
class WidgetUpdateReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val appContext = context.applicationContext
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_DATE_CHANGED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            android.app.AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED -> {
                // WorkManager の定期スケジュールを（再）登録
                WidgetUpdateWorker.schedule(appContext)

                // すぐにウィジェットも更新
                val pendingResult = goAsync()
                CoroutineScope(Dispatchers.IO).launch {
                    try {
                        // Android 15以降は強制停止の解除でも BOOT_COMPLETED が届く。
                        // アラームは毎回復元し、同じ起動中の未変更の Worker だけを維持する。
                        val bootCount = if (intent.action == Intent.ACTION_BOOT_COMPLETED && Build.VERSION.SDK_INT >= 35) {
                            Settings.Global.getInt(appContext.contentResolver, Settings.Global.BOOT_COUNT, -1)
                        } else -1
                        val state = appContext.getSharedPreferences("reminder_refresh", Context.MODE_PRIVATE)
                        val replace = shouldReplaceReminderWork(intent.action, bootCount, state.getInt("last_boot", -1))
                        TaskReminderWorker.rescheduleAll(appContext, forceWorkUpdate = replace)
                        PlanReminderWorker.rescheduleAll(appContext, forceWorkUpdate = replace)
                        LessonStartNotificationWorker.rescheduleAll(appContext, forceWorkUpdate = replace)
                        if (bootCount >= 0 && replace) state.edit { putInt("last_boot", bootCount) }
                        WidgetUpdater.updateAll(appContext)
                    } finally {
                        pendingResult.finish()
                    }
                }
            }
        }
    }
}
