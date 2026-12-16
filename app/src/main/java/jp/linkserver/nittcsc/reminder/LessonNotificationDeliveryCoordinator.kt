package jp.linkserver.nittcsc.reminder

import android.app.NotificationManager
import android.content.Context
import android.os.SystemClock
import android.provider.Settings
import jp.linkserver.nittcsc.logic.*
import kotlinx.coroutines.delay
import org.json.JSONObject

/** 通常通知とLive Updatesを同じロック・永続記録で調停する。通知IDは分離したままにする。 */
internal class LessonNotificationDeliveryCoordinator(
    context: Context,
    private val key: String,
    private val identity: String,
    private val liveSignature: String,
    private val liveNotificationId: Int,
    private val gate: ReminderDeliveryGate
) {
    private val preferences = context.getSharedPreferences("lesson_notification_delivery_state_v3", Context.MODE_PRIVATE)
    private val legacy = context.getSharedPreferences("lesson_notification_deliveries", Context.MODE_PRIVATE)
    private val manager = context.getSystemService(NotificationManager::class.java)
    private val bootCount = Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, -1)

    private fun read(): LessonDeliveryRecord {
        val json = runCatching { JSONObject(preferences.getString(key, "{}").orEmpty()) }.getOrNull()
        if (json?.optString("identity") != identity) return LessonDeliveryRecord(identity,
            standardSent = legacy.getString("$key|false", null) == identity)
        return LessonDeliveryRecord(identity, json.optBoolean("standardSent"),
            runCatching { LessonLivePhase.valueOf(json.optString("phase")) }.getOrDefault(LessonLivePhase.NONE),
            json.optString("liveSignature"), json.optString("owner"), json.optLong("heartbeatElapsed"), json.optInt("bootCount", -1))
    }

    private fun save(record: LessonDeliveryRecord) {
        val json = JSONObject().put("identity", identity).put("standardSent", record.standardSent)
            .put("phase", record.phase.name).put("liveSignature", record.liveSignature).put("owner", record.owner)
            .put("heartbeatElapsed", record.heartbeatElapsed).put("bootCount", record.bootCount)
        // 配信記録はプロセス終了後も確定している必要がある。
        check(preferences.edit().putString(key, json.toString()).commit())
    }

    private fun liveVisible(): Boolean = runCatching {
        manager.activeNotifications.any { it.id == liveNotificationId }
    }.getOrDefault(false)

    suspend fun postLive(owner: String, post: suspend () -> Boolean): Boolean {
        val started = gate.exclusively {
            val state = read()
            if (!state.canPostLive(liveSignature, owner)) return@exclusively null
            val now = SystemClock.elapsedRealtime()
            val updating = state.phase == LessonLivePhase.ACTIVE && state.owner == owner
            val starting = state.copy(phase = LessonLivePhase.STARTING, liveSignature = liveSignature,
                owner = owner, heartbeatElapsed = now, bootCount = bootCount)
            if (!updating) save(starting)
            if (!post()) return@exclusively null
            if (updating && liveVisible()) {
                if (now - state.heartbeatElapsed >= 15_000) save(state.copy(heartbeatElapsed = now))
                return@exclusively state
            }
            if (updating) save(starting)
            starting
        } ?: return false
        if (started.phase == LessonLivePhase.ACTIVE) return true

        // OSの登録を待つ間は他の授業の配信を止めない。待機中に通常通知が送られた場合も上書きしない。
        while (!liveVisible()) {
            if (SystemClock.elapsedRealtime() - started.heartbeatElapsed >= 12_000) return false
            delay(200)
        }
        return gate.exclusively {
            if (read() != started) return@exclusively false
            save(started.copy(phase = LessonLivePhase.ACTIVE, heartbeatElapsed = SystemClock.elapsedRealtime()))
            true
        }
    }

    suspend fun finishLive(owner: String, completed: Boolean): Boolean = gate.exclusively {
        val state = read()
        if (state.owner != owner || state.liveSignature != liveSignature) return@exclusively false
        save(state.copy(phase = if (completed && state.phase == LessonLivePhase.ACTIVE)
            LessonLivePhase.COMPLETED else LessonLivePhase.FAILED))
        manager.cancel(liveNotificationId)
        !completed && !state.standardSent
    }

    suspend fun deliverStandard(
        liveAvailable: Boolean,
        remainingLiveMillis: Long,
        beforeDecision: () -> Unit,
        requestLive: () -> Unit,
        scheduleRecovery: (Long) -> Unit,
        cancelLiveWork: () -> Unit,
        post: () -> Boolean
    ) = gate.exclusively {
        beforeDecision()
        val state = read()
        val now = SystemClock.elapsedRealtime()
        when (lessonStandardDelivery(state, liveSignature, liveAvailable, liveVisible(),
            now, bootCount, remainingLiveMillis)) {
            LessonStandardDelivery.DONE -> Unit
            LessonStandardDelivery.REQUEST_LIVE -> {
                save(state.copy(phase = LessonLivePhase.WAITING, liveSignature = liveSignature,
                    heartbeatElapsed = now, bootCount = bootCount))
                scheduleRecovery(LESSON_LIVE_START_GRACE_MS)
                requestLive()
            }
            LessonStandardDelivery.WAIT_FOR_LIVE -> scheduleRecovery(
                if (state.phase == LessonLivePhase.ACTIVE) 30_000L
                else LESSON_LIVE_START_GRACE_MS - (now - state.heartbeatElapsed)
            )
            LessonStandardDelivery.SEND -> {
                // 古いLive Workerが次の更新で再投稿できないよう、同じロック内で所有権を外す。
                save(state.copy(phase = LessonLivePhase.FAILED, owner = ""))
                cancelLiveWork()
                manager.cancel(liveNotificationId)
                if (post()) {
                    save(state.copy(standardSent = true, phase = LessonLivePhase.FAILED, owner = ""))
                    legacy.edit().putString("$key|false", identity).commit()
                }
            }
        }
    }
}
