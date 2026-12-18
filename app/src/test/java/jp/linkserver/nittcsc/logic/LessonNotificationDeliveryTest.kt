package jp.linkserver.nittcsc.logic

import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test

class LessonNotificationDeliveryTest {
    private val identity = "2026-11-09T08:30"
    private val liveSignature = "early3"
    private val boot = 12
    private val now = 100_000L
    private fun decide(state: LessonDeliveryRecord, available: Boolean = true, visible: Boolean = true,
        elapsed: Long = now, currentBoot: Int = boot, remaining: Long = 60_000) =
        lessonStandardDelivery(state, liveSignature, available, visible, elapsed, currentBoot, remaining)
    private fun active() = LessonDeliveryRecord(identity, phase = LessonLivePhase.ACTIVE,
        liveSignature = liveSignature, owner = "live-worker", heartbeatElapsed = now, bootCount = boot)

    @Test fun successfullyPostedLiveSuppressesStandardAndNormalCompletionIsRemembered() {
        assertEquals(LessonStandardDelivery.WAIT_FOR_LIVE, decide(active()))
        assertEquals(LessonStandardDelivery.FINISH_LIVE, decide(active(), visible = false, remaining = 0))
        assertEquals(LessonStandardDelivery.DONE, decide(active().copy(phase = LessonLivePhase.COMPLETED), visible = false))
    }

    @Test fun failedStartAndDeniedPromotionUseStandardWithoutConsumingDelivery() {
        val failed = active().copy(phase = LessonLivePhase.FAILED)
        assertEquals(LessonStandardDelivery.SEND, decide(failed, visible = false))
        assertEquals(LessonStandardDelivery.SEND, decide(LessonDeliveryRecord(identity), available = false))
        assertEquals(LessonStandardDelivery.DONE, decide(failed.copy(standardSent = true)))
    }

    @Test fun delayedStandardRequestsLiveOnceAndWaitsFromFirstDecision() {
        val empty = LessonDeliveryRecord(identity)
        // 10分前の通知が実機で約23秒遅れて開始したケース。
        assertEquals(LessonStandardDelivery.REQUEST_LIVE, decide(empty, visible = false, remaining = 577_000))
        val waiting = active().copy(phase = LessonLivePhase.WAITING, owner = "")
        assertTrue(waiting.canPostLive(liveSignature, "live-worker"))
        assertEquals(LessonStandardDelivery.WAIT_FOR_LIVE, decide(waiting, visible = false, elapsed = now + 14_999))
        assertEquals(LessonStandardDelivery.SEND, decide(waiting, visible = false, elapsed = now + LESSON_LIVE_START_GRACE_MS))
        assertEquals(LessonStandardDelivery.SEND, decide(waiting, currentBoot = boot + 1))
        assertEquals(LessonStandardDelivery.SEND, decide(waiting, available = false))
    }

    @Test fun endingCountdownDoesNotDelayStandardOrDuplicateAnActiveLive() {
        for (remaining in listOf(-1L, 0L, LESSON_LIVE_START_GRACE_MS)) {
            assertEquals(LessonStandardDelivery.SEND, decide(LessonDeliveryRecord(identity), remaining = remaining))
            if (remaining > 0) assertEquals(LessonStandardDelivery.WAIT_FOR_LIVE, decide(active(), remaining = remaining))
            else assertEquals(LessonStandardDelivery.FINISH_LIVE, decide(active(), remaining = remaining))
        }
    }

    @Test fun updatesExpireAtOriginalTargetAndIdsStaySeparate() {
        val end = now + 15_000
        assertEquals(15_000L, liveTimeoutMillis(end, now))
        assertEquals(50L, liveTimeoutMillis(end, end - 50))
        assertEquals(0L, liveTimeoutMillis(end, end + 5_481_000))
        val day = java.time.LocalDate.of(2026, 12, 18)
        assertEquals(32, (0..15).flatMap { listOf(lessonNotificationId(day, it, true),
            lessonNotificationId(day, it, false)) }.distinct().size)
    }

    @Test fun startingLiveHasBoundedGraceForNotificationRegistration() {
        val starting = active().copy(phase = LessonLivePhase.STARTING)
        assertEquals(LessonStandardDelivery.WAIT_FOR_LIVE, decide(starting, visible = false))
        assertEquals(LessonStandardDelivery.SEND, decide(starting, visible = false, elapsed = now + LESSON_LIVE_START_GRACE_MS))
    }

    @Test fun missingNotificationDeadProcessRebootAndSettingChangePermitFallback() {
        assertEquals(LessonStandardDelivery.SEND, decide(active(), visible = false))
        assertEquals(LessonStandardDelivery.SEND, decide(active(), elapsed = now + LESSON_LIVE_HEARTBEAT_TIMEOUT_MS))
        assertEquals(LessonStandardDelivery.SEND, decide(active(), currentBoot = boot + 1))
        assertEquals(LessonStandardDelivery.SEND, decide(active().copy(liveSignature = "old-setting")))
    }

    @Test fun successfulStandardPreventsLateLiveAndOtherWorkerCannotTakeOverActiveLive() {
        assertFalse(active().canPostLive("stale-setting", "late-worker"))
        assertFalse(active().copy(phase = LessonLivePhase.FAILED).canPostLive(liveSignature, "live-worker"))
        assertFalse(active().copy(standardSent = true).canPostLive(liveSignature, "late-worker"))
        assertFalse(active().canPostLive(liveSignature, "alarm-fallback-worker"))
        assertTrue(active().canPostLive(liveSignature, "live-worker"))
        assertTrue(active().copy(phase = LessonLivePhase.FAILED).canPostLive(liveSignature, "retry-worker"))
        assertFalse(active().copy(phase = LessonLivePhase.COMPLETED).canPostLive(liveSignature, "retry-worker"))
    }

    @Test fun alarmFallbackAndLiveShareOneGateRegardlessOfArrivalOrder() = runBlocking {
        for (liveFirst in listOf(false, true)) {
            var persisted = LessonDeliveryRecord(identity)
            val gate = ReminderDeliveryGate()
            var standards = 0
            var lives = 0
            val standard: suspend () -> Unit = {
                gate.exclusively {
                    when (decide(persisted, visible = persisted.phase == LessonLivePhase.ACTIVE)) {
                        LessonStandardDelivery.REQUEST_LIVE -> persisted = active().copy(phase = LessonLivePhase.WAITING, owner = "")
                        LessonStandardDelivery.SEND -> {
                            standards++; persisted = persisted.copy(standardSent = true)
                        }
                        else -> Unit
                    }
                }
            }
            val live: suspend () -> Unit = {
                gate.exclusively {
                    if (persisted.canPostLive(liveSignature, "live-worker") && persisted.phase != LessonLivePhase.ACTIVE) {
                        lives++; persisted = active()
                    }
                }
            }
            if (liveFirst) { live(); standard() } else { standard(); live() }
            coroutineScope { List(10) { async { standard() } }.awaitAll() }
            assertEquals(1, lives)
            assertEquals(0, standards)
            // プロセスを再作成しても同じ永続記録で抑制できる。
            ReminderDeliveryGate().exclusively { assertEquals(LessonStandardDelivery.WAIT_FOR_LIVE, decide(persisted)) }
        }
    }
}
