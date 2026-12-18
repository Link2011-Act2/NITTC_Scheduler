package jp.linkserver.nittcsc.logic

enum class LessonLivePhase { NONE, WAITING, STARTING, ACTIVE, COMPLETED, FAILED }

data class LessonDeliveryRecord(
    val identity: String,
    val standardSent: Boolean = false,
    val phase: LessonLivePhase = LessonLivePhase.NONE,
    val liveSignature: String = "",
    val owner: String = "",
    val heartbeatElapsed: Long = 0,
    val bootCount: Int = -1,
    val deadline: Long = Long.MAX_VALUE
)

enum class LessonStandardDelivery { DONE, REQUEST_LIVE, WAIT_FOR_LIVE, FINISH_LIVE, SEND }

internal fun liveTimeoutMillis(endMillis: Long, nowMillis: Long) =
    (endMillis - nowMillis).coerceAtLeast(0L)

internal fun lessonNotificationId(date: java.time.LocalDate, index: Int, live: Boolean): Int =
    40_000 + (date.toEpochDay() % 10_000).toInt() * 20 + index + if (live) 1_000_000 else 0

fun LessonDeliveryRecord.canPostLive(signature: String, workerOwner: String): Boolean =
    !standardSent && phase != LessonLivePhase.COMPLETED &&
        when (phase) {
            LessonLivePhase.STARTING, LessonLivePhase.ACTIVE -> owner == workerOwner && liveSignature == signature
            LessonLivePhase.FAILED -> owner != workerOwner
            else -> true
        }

const val LESSON_LIVE_START_GRACE_MS = 15_000L
const val LESSON_LIVE_HEARTBEAT_TIMEOUT_MS = 45_000L

fun LessonDeliveryRecord.hasFreshLiveLease(nowElapsed: Long, currentBoot: Int): Boolean =
    bootCount == currentBoot && nowElapsed >= heartbeatElapsed &&
        nowElapsed - heartbeatElapsed < if (phase == LessonLivePhase.ACTIVE)
            LESSON_LIVE_HEARTBEAT_TIMEOUT_MS else LESSON_LIVE_START_GRACE_MS

/** 成功したLive Updatesだけを優先し、停止したWorkerの古い記録では抑制しない。 */
fun lessonStandardDelivery(
    record: LessonDeliveryRecord,
    liveSignature: String,
    liveAvailable: Boolean,
    liveVisible: Boolean,
    nowElapsed: Long,
    bootCount: Int,
    remainingLiveMillis: Long
): LessonStandardDelivery {
    if (record.standardSent || record.phase == LessonLivePhase.COMPLETED) return LessonStandardDelivery.DONE
    if (!liveAvailable) return LessonStandardDelivery.SEND
    // 両方の起動が遅れても、最初の通常通知判定から一度だけ起動猶予を設ける。
    if (record.phase == LessonLivePhase.NONE && remainingLiveMillis > LESSON_LIVE_START_GRACE_MS)
        return LessonStandardDelivery.REQUEST_LIVE
    if (record.liveSignature != liveSignature || !record.hasFreshLiveLease(nowElapsed, bootCount))
        return LessonStandardDelivery.SEND
    if (record.phase == LessonLivePhase.ACTIVE && (liveVisible || remainingLiveMillis <= 0))
        return if (remainingLiveMillis <= 0) LessonStandardDelivery.FINISH_LIVE else LessonStandardDelivery.WAIT_FOR_LIVE
    if (remainingLiveMillis > 0 && (record.phase == LessonLivePhase.WAITING || record.phase == LessonLivePhase.STARTING))
        return LessonStandardDelivery.WAIT_FOR_LIVE
    return LessonStandardDelivery.SEND
}
