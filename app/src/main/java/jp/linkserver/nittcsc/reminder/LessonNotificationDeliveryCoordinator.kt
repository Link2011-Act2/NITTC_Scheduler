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
    private val gate: ReminderDeliveryGate,
    private val visible: (Int) -> Boolean = { id ->
        context.getSystemService(NotificationManager::class.java).activeNotifications.any { it.id == id }
    },
    private val cancel: (Int) -> Unit = { id -> context.getSystemService(NotificationManager::class.java).cancel(id) },
    private val isCurrentPlan: () -> Boolean
) {
    private val preferences = context.getSharedPreferences("lesson_notification_delivery_state_v3", Context.MODE_PRIVATE)
    private val legacy = context.getSharedPreferences("lesson_notification_deliveries", Context.MODE_PRIVATE)
    private val bootCount = Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, -1)

    private fun read(): LessonDeliveryRecord {
        val json = runCatching { JSONObject(preferences.getString(key, "{}").orEmpty()) }.getOrNull()
        if (json?.optString("identity") != identity) return LessonDeliveryRecord(identity,
            standardSent = legacy.getString("$key|false", null) == identity)
        return LessonDeliveryRecord(identity, json.optBoolean("standardSent"),
            runCatching { LessonLivePhase.valueOf(json.optString("phase")) }.getOrDefault(LessonLivePhase.NONE),
            json.optString("liveSignature"), json.optString("owner"), json.optLong("heartbeatElapsed"), json.optInt("bootCount", -1),
            json.optLong("deadline", Long.MAX_VALUE))
    }

    private fun save(record: LessonDeliveryRecord) {
        val json = JSONObject().put("identity", identity).put("standardSent", record.standardSent)
            .put("phase", record.phase.name).put("liveSignature", record.liveSignature).put("owner", record.owner)
            .put("heartbeatElapsed", record.heartbeatElapsed).put("bootCount", record.bootCount).put("deadline", record.deadline)
        // 配信記録はプロセス終了後も確定している必要がある。
        check(preferences.edit().putString(key, json.toString()).commit())
    }

    private fun liveVisible(): Boolean = runCatching {
        visible(liveNotificationId)
    }.getOrDefault(false)

    suspend fun postLive(owner: String, deadline: Long = Long.MAX_VALUE, post: suspend () -> Boolean): Boolean {
        val started = gate.exclusively {
            if (!isCurrentPlan() || System.currentTimeMillis() >= deadline) return@exclusively null
            val previous = read()
            val state = if (previous.liveSignature != liveSignature && !previous.standardSent)
                LessonDeliveryRecord(identity) else previous
            if (!state.canPostLive(liveSignature, owner)) return@exclusively null
            val now = SystemClock.elapsedRealtime()
            val updating = state.phase == LessonLivePhase.ACTIVE && state.owner == owner
            val starting = state.copy(phase = LessonLivePhase.STARTING, liveSignature = liveSignature,
                owner = owner, heartbeatElapsed = now, bootCount = bootCount, deadline = deadline)
            if (!updating) save(starting)
            if (!post() || System.currentTimeMillis() >= deadline) return@exclusively null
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
            val left = liveTimeoutMillis(deadline, System.currentTimeMillis())
            if (left == 0L || SystemClock.elapsedRealtime() - started.heartbeatElapsed >= 12_000) return false
            delay(minOf(200L, left))
        }
        return gate.exclusively {
            if (!isCurrentPlan() || read() != started || System.currentTimeMillis() >= deadline) return@exclusively false
            save(started.copy(phase = LessonLivePhase.ACTIVE, heartbeatElapsed = SystemClock.elapsedRealtime()))
            true
        }
    }

    suspend fun finishLive(owner: String, completed: Boolean): Boolean = gate.exclusively {
        val state = read()
        if (state.owner != owner || state.liveSignature != liveSignature ||
            state.phase !in listOf(LessonLivePhase.STARTING, LessonLivePhase.ACTIVE)) return@exclusively false
        val finished = state.phase == LessonLivePhase.ACTIVE && (completed || System.currentTimeMillis() >= state.deadline)
        cancel(liveNotificationId)
        save(state.copy(phase = if (finished) LessonLivePhase.COMPLETED else LessonLivePhase.FAILED))
        !finished && !state.standardSent && isCurrentPlan()
    }

    // WorkManager の再起動後も、元の授業・期限・投稿者の全てが一致するときだけ取り消す。
    suspend fun expireLive(owner: String, deadline: Long, now: Long, stopOwner: () -> Unit) = gate.exclusively {
        val state = read()
        if (state.owner != owner || state.liveSignature != liveSignature || state.deadline != deadline ||
            now < deadline || state.phase !in listOf(LessonLivePhase.STARTING, LessonLivePhase.ACTIVE)) return@exclusively
        stopOwner()
        cancel(liveNotificationId)
        val completed = state.phase == LessonLivePhase.ACTIVE && state.hasFreshLiveLease(SystemClock.elapsedRealtime(), bootCount)
        save(state.copy(phase = if (completed) LessonLivePhase.COMPLETED else LessonLivePhase.FAILED))
    }

    suspend fun deliverStandard(
        liveAvailable: Boolean,
        remaining: () -> Long,
        beforeDecision: () -> Unit,
        requestLive: () -> Unit,
        scheduleRecovery: (Long) -> Unit,
        cancelLiveWork: () -> Unit,
        post: () -> Boolean
    ) = gate.exclusively {
        beforeDecision()
        if (!isCurrentPlan()) return@exclusively
        val state = read()
        val now = SystemClock.elapsedRealtime()
        val remainingLiveMillis = remaining()
        when (lessonStandardDelivery(state, liveSignature, liveAvailable, liveVisible(),
            now, bootCount, remainingLiveMillis)) {
            LessonStandardDelivery.DONE -> Unit
            LessonStandardDelivery.FINISH_LIVE -> {
                save(state.copy(phase = LessonLivePhase.COMPLETED, owner = ""))
                cancelLiveWork()
                cancel(liveNotificationId)
            }
            LessonStandardDelivery.REQUEST_LIVE -> {
                save(state.copy(phase = LessonLivePhase.WAITING, liveSignature = liveSignature,
                    heartbeatElapsed = now, bootCount = bootCount))
                scheduleRecovery(LESSON_LIVE_START_GRACE_MS)
                requestLive()
            }
            LessonStandardDelivery.WAIT_FOR_LIVE -> scheduleRecovery(
                minOf(remainingLiveMillis, if (state.phase == LessonLivePhase.ACTIVE) 30_000L
                else LESSON_LIVE_START_GRACE_MS - (now - state.heartbeatElapsed))
            )
            LessonStandardDelivery.SEND -> {
                // 古いLive Workerが次の更新で再投稿できないよう、同じロック内で所有権を外す。
                save(state.copy(phase = LessonLivePhase.FAILED, owner = ""))
                cancelLiveWork()
                cancel(liveNotificationId)
                if (post()) {
                    save(state.copy(standardSent = true, phase = LessonLivePhase.FAILED, owner = ""))
                    legacy.edit().putString("$key|false", identity).commit()
                }
            }
        }
    }
}
