package jp.linkserver.nittcsc.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.calculateTargetValue
import androidx.compose.animation.core.spring
import androidx.compose.animation.splineBasedDecay
import androidx.compose.foundation.gestures.FlingBehavior
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.ScrollScope
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberScrollableState
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import jp.linkserver.nittcsc.R
import jp.linkserver.nittcsc.logic.SchoolTermRef
import jp.linkserver.nittcsc.logic.SktjfTermTimeline
import jp.linkserver.nittcsc.logic.TimetableTerm
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** 各学期の配置。タップ判定で使う。描画のたびに書き換えるので状態にはしない。 */
private class TimelinePlacements {
    var indices = IntArray(0)
    var centers = FloatArray(0)
    var halfWidths = FloatArray(0)
    var presences = FloatArray(0)
}

/**
 * 配信時間割の学期タイムライン。前期・後期を年度ごとにまとめ、横スクロールに応じて形を連続的に変える。
 *
 * - 選択中の学期は横に展開し、学期名を表示する（色ではなく大きさで表す）。
 * - [recommended] は形にかかわらず強調色で表示する。
 * - [actualCurrentYear] は初期表示でどこまでを点状に省略するかだけに使う。
 * スクロールでは選択を変えない。
 */
@Composable
internal fun SktjfTermTimeline(
    terms: List<SchoolTermRef>,
    recommended: SchoolTermRef?,
    actualCurrentYear: Int,
    selected: SchoolTermRef?,
    onSelect: (SchoolTermRef) -> Unit,
    enabled: Boolean,
    modifier: Modifier = Modifier
) {
    if (terms.isEmpty()) return
    val density = LocalDensity.current
    val colors = MaterialTheme.colorScheme
    val labelStyle = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold)
    val measurer = rememberTextMeasurer()
    val firstLabel = stringResource(R.string.sktjf_timeline_label_first)
    val secondLabel = stringResource(R.string.sktjf_timeline_label_second)
    val firstDescription = stringResource(R.string.sktjf_timeline_description_first)
    val secondDescription = stringResource(R.string.sktjf_timeline_description_second)
    val recommendedState = stringResource(R.string.sktjf_timeline_recommended)
    fun label(term: SchoolTermRef) = (if (term.term == TimetableTerm.FIRST) firstLabel else secondLabel)
        .format(term.academicYear % 100)
    fun description(term: SchoolTermRef) = (if (term.term == TimetableTerm.FIRST) firstDescription else secondDescription)
        .format(term.academicYear)

    // 寸法。展開表示の幅と高さは学期名の実寸から決め、文字倍率を上げても収まるようにする。
    val labelSizes = remember(terms, labelStyle, density, firstLabel, secondLabel) {
        terms.map { measurer.measure(label(it), labelStyle, softWrap = false, maxLines = 1).size }
    }
    val dot = with(density) { 8.dp.toPx() }
    val compact = with(density) { 20.dp.toPx() }
    val gap = with(density) { 4.dp.toPx() }
    val yearGapDot = with(density) { 10.dp.toPx() }
    val yearGapBar = with(density) { 14.dp.toPx() }
    val barHeight = max(with(density) { 44.dp.toPx() }, labelSizes.maxOf { it.height } + with(density) { 20.dp.toPx() })
    val expanded = max(with(density) { 88.dp.toPx() }, labelSizes.maxOf { it.width } + with(density) { 36.dp.toPx() })
    val verticalPadding = with(density) { 6.dp.toPx() }
    val rowHeight = barHeight + verticalPadding * 2
    val pitch = compact + yearGapBar

    BoxWithConstraints(modifier.fillMaxWidth()) {
        val width = constraints.maxWidth.toFloat()
        val capacity = SktjfTermTimeline.capacity(width, expanded, compact, dot, gap, yearGapDot, yearGapBar)
        val recommendedIndex = terms.indexOf(recommended)
        val initialStart = SktjfTermTimeline.initialWindowStart(terms, actualCurrentYear, recommendedIndex, capacity)
        val range = SktjfTermTimeline.anchorRange(terms.size, initialStart, capacity)
        // 窓の左端。学期の並びが変わったときだけ初期表示へ戻し、画面幅の変化では範囲内に収めるだけにする。
        var anchor by remember(terms) { mutableFloatStateOf(initialStart.toFloat()) }
        LaunchedEffect(range) { anchor = anchor.coerceIn(range) }
        val currentRange by rememberUpdatedState(range)
        val scope = rememberCoroutineScope()
        val scrollState = rememberScrollableState { delta ->
            val previous = anchor
            anchor = (previous - delta / pitch).coerceIn(currentRange)
            -(anchor - previous) * pitch
        }
        val decay = remember(density) { splineBasedDecay<Float>(density) }
        // 指を離したら学期単位の位置へ吸着する。勢いがあればその先の位置を目標にする。
        val fling = remember(decay, pitch) {
            object : FlingBehavior {
                override suspend fun ScrollScope.performFling(initialVelocity: Float): Float {
                    val projected = decay.calculateTargetValue(0f, initialVelocity)
                    val target = SktjfTermTimeline.snap(anchor - projected / pitch, currentRange)
                    val distance = -(target - anchor) * pitch
                    var last = 0f
                    animate(0f, distance, initialVelocity, spring(Spring.DampingRatioNoBouncy, Spring.StiffnessMediumLow)) { value, _ ->
                        scrollBy(value - last); last = value
                    }
                    return 0f
                }
            }
        }

        // 展開の度合い。選択の変更では以前の選択が縮み、新しい選択が伸びる。連続タップでは途中の値から続ける。
        val selectedIndex = terms.indexOf(selected)
        val expansion = remember(terms) {
            mutableStateMapOf<Int, Animatable<Float, AnimationVector1D>>().apply {
                if (selectedIndex >= 0) put(selectedIndex, Animatable(1f))
            }
        }
        val expandSpec = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()
        LaunchedEffect(selectedIndex, terms) {
            if (selectedIndex >= 0 && selectedIndex !in expansion) expansion[selectedIndex] = Animatable(0f)
            expansion.toList().forEach { (index, value) ->
                launch {
                    val target = if (index == selectedIndex) 1f else 0f
                    value.animateTo(target, expandSpec)
                    if (target == 0f && expansion[index] === value) expansion.remove(index)
                }
            }
        }
        fun expansionOf(index: Int) = expansion[index]?.value ?: 0f

        val composed by remember(terms, capacity) {
            derivedStateOf { SktjfTermTimeline.composedRange(anchor, capacity, terms.size) }
        }
        val placements = remember { TimelinePlacements() }
        val currentOnSelect by rememberUpdatedState(onSelect)
        fun choose(index: Int) {
            if (!enabled || index !in terms.indices) return
            // 窓の外（点状表示など）を選んだ場合は、その学期が窓に入る位置まで動かす。
            val target = SktjfTermTimeline.anchorToReveal(index, anchor, capacity, currentRange)
            if (target != anchor) scope.launch { scrollState.animateScrollBy(-(target - anchor) * pitch) }
            currentOnSelect(terms[index])
        }

        Layout(
            modifier = Modifier
                .fillMaxWidth()
                .clipToBounds()
                .selectableGroup()
                .scrollable(scrollState, Orientation.Horizontal, flingBehavior = fling)
                .pointerInput(enabled, terms) {
                    detectTapGestures { offset ->
                        // 細い学期や点も押しやすいよう、押した位置に最も近い学期を選ぶ。
                        var best = -1
                        var bestDistance = Float.MAX_VALUE
                        for (slot in placements.indices.indices) {
                            if (placements.presences[slot] < 0.5f) continue
                            val distance = abs(offset.x - placements.centers[slot])
                            val reach = max(placements.halfWidths[slot] + yearGapBar, 24.dp.toPx())
                            if (distance <= reach && distance < bestDistance) { best = placements.indices[slot]; bestDistance = distance }
                        }
                        if (best >= 0) choose(best)
                    }
                },
            content = {
                for (index in composed) key(terms[index]) {
                    val term = terms[index]
                    val isRecommended = index == recommendedIndex
                    val barColor = if (isRecommended) colors.primary else colors.secondaryContainer
                    val dotColor = if (isRecommended) colors.primary else colors.outline
                    val textColor = if (isRecommended) colors.onPrimary else colors.onSecondaryContainer
                    val isSelected = index == selectedIndex
                    val stateText = if (isRecommended) recommendedState else null
                    Box(
                        Modifier
                            .clearAndSetSemantics {
                                contentDescription = description(term)
                                role = Role.RadioButton
                                this.selected = isSelected
                                stateText?.let { stateDescription = it }
                                if (enabled) onClick { choose(index); true } else disabled()
                            }
                            .graphicsLayer {
                                alpha = SktjfTermTimeline.presence(SktjfTermTimeline.distanceOutside(index, anchor, capacity))
                            }
                            .drawBehind {
                                val fullness = SktjfTermTimeline.fullness(SktjfTermTimeline.distanceOutside(index, anchor, capacity))
                                drawRoundRect(lerp(dotColor, barColor, fullness),
                                    cornerRadius = CornerRadius(min(size.width, size.height) / 2f))
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(label(term), style = labelStyle, color = textColor, softWrap = false, maxLines = 1,
                            modifier = Modifier.wrapContentSize(unbounded = true).graphicsLayer {
                                val fullness = SktjfTermTimeline.fullness(SktjfTermTimeline.distanceOutside(index, anchor, capacity))
                                // 幅が十分に広がってから学期名を出す。
                                alpha = ((expansionOf(index) * fullness - 0.6f) / 0.4f).coerceIn(0f, 1f)
                            })
                    }
                }
            }
        ) { measurables, constraints ->
            val indices = composed.toList()
            val count = measurables.size.coerceAtMost(indices.size)
            val widths = FloatArray(count); val heights = FloatArray(count)
            val fullnesses = FloatArray(count); val presences = FloatArray(count)
            for (slot in 0 until count) {
                val index = indices[slot]
                val distance = SktjfTermTimeline.distanceOutside(index, anchor, capacity)
                val fullness = SktjfTermTimeline.fullness(distance)
                val presence = SktjfTermTimeline.presence(distance)
                val grow = expansionOf(index) * fullness
                widths[slot] = (lerp(dot, compact, fullness) + grow * (expanded - compact)) * presence
                heights[slot] = lerp(dot, barHeight, fullness) * presence
                fullnesses[slot] = fullness; presences[slot] = presence
            }
            // 前の学期との間隔。年度が変わる位置だけ広げ、点状表示ではやや詰める。消えかけの学期の間隔は一緒に縮める。
            val gaps = FloatArray(count)
            for (slot in 1 until count) {
                val yearGap = SktjfTermTimeline.isYearBoundaryBefore(terms, indices[slot])
                val shape = min(fullnesses[slot], fullnesses[slot - 1])
                val base = if (yearGap) lerp(yearGapDot, yearGapBar, shape) else gap
                gaps[slot] = base * min(presences[slot], presences[slot - 1])
            }
            val total = (0 until count).sumOf { (widths[it] + gaps[it]).toDouble() }.toFloat()
            val width = constraints.maxWidth
            val height = rowHeight.toInt()
            // 全体を中央にそろえる。幅は連続的に変わるので位置も飛ばない。
            var x = (width - total) / 2f
            val centers = FloatArray(count); val halves = FloatArray(count)
            val placeables = (0 until count).map { slot ->
                x += gaps[slot]
                val w = widths[slot].coerceAtLeast(0f)
                centers[slot] = x + w / 2f; halves[slot] = w / 2f
                val placeable = measurables[slot].measure(Constraints.fixed(w.toInt().coerceAtLeast(0), heights[slot].toInt().coerceAtLeast(0)))
                val left = x
                x += w
                placeable to left
            }
            placements.indices = IntArray(count) { indices[it] }
            placements.centers = centers; placements.halfWidths = halves; placements.presences = presences
            layout(width, height) {
                placeables.forEachIndexed { slot, (placeable, left) ->
                    // 下端をそろえ、点から縮小表示へは上方向へ伸ばす。
                    placeable.place(left.toInt(), (height - verticalPadding - placeable.height).toInt())
                }
            }
        }
    }
}
