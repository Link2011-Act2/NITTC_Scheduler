package jp.linkserver.nittcsc.ui

import androidx.compose.animation.core.AnimationState
import androidx.compose.animation.core.DecayAnimationSpec
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animateDecay
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.animation.rememberSplineBasedDecay
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import androidx.compose.ui.unit.Velocity
import jp.linkserver.nittcsc.logic.PdfScrollGeometry
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import kotlin.math.roundToLong

internal class PdfViewport(
    aspects: FloatArray,
    private val width: Int,
    gap: Int,
    private val list: LazyListState,
    private val zoom: MutableFloatState,
    private val horizontal: MutableFloatState
) {
    private val pageWidth by derivedStateOf { (width * zoom.floatValue).roundToInt() }
    val geometry by derivedStateOf { PdfScrollGeometry(aspects, pageWidth, gap) }
    val zoomed get() = zoom.floatValue > 1f
    private val maxX get() = (geometry.width - width).toFloat()
    val x get() = horizontal.floatValue.coerceIn(0f, maxX)
    var transforming by mutableStateOf(false)
        private set
    private var y = 0.0
    private var pendingZoom = false
    var motion: Job? = null

    fun stopMotion() {
        motion?.cancel()
        motion = null
        pendingZoom = false
    }

    fun scrollX(value: Float) {
        horizontal.floatValue = value.coerceIn(0f, maxX)
    }

    fun begin() {
        if (!pendingZoom) y = geometry.pixel(list.firstVisibleItemIndex, list.firstVisibleItemScrollOffset).toDouble()
        transforming = true
    }

    fun end() { transforming = false }

    suspend fun toggleZoom(anchor: Offset, height: Int) {
        begin()
        try {
            animate(zoom.floatValue, if (zoomed) 1f else 2f, animationSpec = tween(240)) { value, _ ->
                transform(anchor, anchor, value / zoom.floatValue, height)
            }
        } finally {
            end()
        }
    }

    fun transform(previous: Offset, current: Offset, factor: Float, height: Int) {
        val old = geometry
        val left = x
        zoom.floatValue = (zoom.floatValue * factor).coerceIn(1f, 4f)
        val next = geometry
        scrollX((left + previous.x) * (next.width.toFloat() / old.width) - current.x)
        // 同一フレーム内に複数の入力が届いても、再測定前のリスト位置に戻さない。
        val top = (old.mapTo(next, y + previous.y) - current.y).coerceIn(0.0, next.distance(height).toDouble())
        val moved = top.roundToLong() != y.roundToLong()
        y = top
        if (old !== next) pendingZoom = true
        if (!pendingZoom && moved) scrollToAnchor(next)
    }

    // 古いページ高で新しいオフセットが次ページに繰り越されるのを防ぐ。
    fun onGeometryApplied(applied: PdfScrollGeometry) {
        if (pendingZoom && applied === geometry) {
            pendingZoom = false
            scrollToAnchor(applied)
        }
    }

    private fun scrollToAnchor(target: PdfScrollGeometry) {
        val (page, offset) = target.positionAt(y.roundToLong())
        list.requestScrollToItem(page, offset)
    }

    suspend fun fling(velocity: Offset, decay: DecayAnimationSpec<Offset>) {
        list.scroll {
            var last = Offset.Zero
            AnimationState(Offset.VectorConverter, Offset.Zero, velocity).animateDecay(decay) {
                val delta = value - last
                last = value
                val left = x
                scrollX(left - delta.x)
                val consumed = scrollBy(-delta.y)
                if (x == left && consumed == 0f && delta != Offset.Zero) cancelAnimation()
            }
        }
    }
}

@Composable
internal fun Modifier.pdfGestures(viewport: PdfViewport): Modifier {
    val decay = rememberSplineBasedDecay<Offset>()
    return pointerInput(viewport, decay) {
        coroutineScope {
            var lastTap: Pair<Long, Offset>? = null
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                viewport.motion?.cancel()
                val prior = lastTap
                lastTap = null
                var tap = true
                val tracker = VelocityTracker()
                tracker.addPointerInputChange(down)
                var fingers = 1
                var controlled = false
                try {
                    do {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val pressed = event.changes.count { it.pressed }
                        if (event.changes.size != 1 ||
                            (event.changes.first().position - down.position).getDistance() > viewConfiguration.touchSlop ||
                            event.changes.first().uptimeMillis - down.uptimeMillis >= viewConfiguration.longPressTimeoutMillis
                        ) tap = false
                        // 等倍の縦ドラッグは LazyColumn に任せ、ピンチ後は全指が離れるまで引き継ぐ。
                        if (!controlled && (pressed >= 2 || viewport.zoomed)) {
                            controlled = true
                            viewport.begin()
                        }
                        if (controlled) {
                            if (pressed != fingers) {
                                // 指の増減による重心の変化を移動量や慣性に含めない。
                                if (pressed > 0) tracker.resetTracking()
                            } else if (pressed > 0) {
                                viewport.transform(event.calculateCentroid(false), event.calculateCentroid(),
                                    event.calculateZoom(), size.height)
                            }
                            if (pressed == 1) {
                                tracker.addPointerInputChange(event.changes.first { it.pressed })
                            } else if (pressed == 0 && fingers == 1) {
                                tracker.addPointerInputChange(event.changes.first())
                            }
                            event.changes.forEach { it.consume() }
                        }
                        if (pressed == 0) {
                            if (tap) {
                                val up = event.changes.first()
                                lastTap = up.uptimeMillis to up.position
                            }
                            break
                        }
                        fingers = pressed
                    } while (true)
                } finally {
                    if (controlled) viewport.end()
                }
                if (tap && prior != null &&
                    down.uptimeMillis - prior.first in viewConfiguration.doubleTapMinTimeMillis..viewConfiguration.doubleTapTimeoutMillis &&
                    (down.position - prior.second).getDistance() <= 4 * viewConfiguration.touchSlop) {
                    lastTap = null
                    val height = size.height
                    viewport.motion = launch { viewport.toggleZoom(down.position, height) }
                } else if (!tap && controlled && fingers == 1) {
                    val limit = viewConfiguration.maximumFlingVelocity
                    val speed = tracker.calculateVelocity(Velocity(limit, limit))
                    val velocity = Offset(speed.x, speed.y)
                    if (velocity.getDistance() >= viewConfiguration.minimumFlingVelocity) {
                        viewport.motion = launch { viewport.fling(velocity, decay) }
                    }
                }
            }
        }
    }
}
