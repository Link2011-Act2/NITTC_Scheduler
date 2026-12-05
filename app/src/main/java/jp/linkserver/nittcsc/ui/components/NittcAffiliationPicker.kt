@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package jp.linkserver.nittcsc.ui.components

import android.animation.ValueAnimator
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.calculateTargetValue
import androidx.compose.animation.core.snap
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.rememberSplineBasedDecay
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Text
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorProducer
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.offset
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import jp.linkserver.nittcsc.R
import jp.linkserver.nittcsc.logic.NittcAffiliationSelection
import jp.linkserver.nittcsc.logic.wheelSettleVelocity
import jp.linkserver.nittcsc.logic.wheelSnapIndex
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

/** 展開時にホイールが表示する行数。中央が選択行になる奇数にする。 */
private const val WheelVisibleRows = 5
/** 端を越えてドラッグしたときの抵抗。 */
private const val WheelOverscrollResistance = 0.35f
private const val WheelOverscrollLimit = 0.6f

/**
 * 画面内の所属ピッカーを、操作部品のない場所のタップでまとめて折りたたむための状態。
 * 画面またはダイアログの外枠に [collapseAffiliationPickersOnOutsideTap] を付け、
 * 同じ状態を [NittcAffiliationPicker] に渡す。
 */
@Stable
internal class AffiliationPickerCollapseState {
    private val collapseActions = mutableMapOf<Any, () -> Unit>()
    /** ピッカーの中で始まった操作のポインターID。外側タップとして扱わない。 */
    private var insidePointer: PointerId? = null

    internal fun register(token: Any, collapse: () -> Unit) { collapseActions[token] = collapse }
    internal fun unregister(token: Any) { collapseActions.remove(token) }
    internal fun markInside(pointer: PointerId) { insidePointer = pointer }
    internal fun startedInside(pointer: PointerId) = insidePointer == pointer
    internal fun collapseAll() { collapseActions.values.toList().forEach { it() } }
}

@Composable
internal fun rememberAffiliationPickerCollapseState(): AffiliationPickerCollapseState =
    remember { AffiliationPickerCollapseState() }

/**
 * 子の操作部品が処理しなかったタップだけを外側タップとして扱い、ピッカーを折りたたむ。
 * イベントは消費しないため、子の操作・スクロール・スワイプを妨げない。
 * ボタン・スイッチ・チェックボックス・ラジオボタン・入力欄・クリック可能な行は
 * タップを消費するので対象外になり、指が動いたスクロールも対象外になる。
 */
internal fun Modifier.collapseAffiliationPickersOnOutsideTap(state: AffiliationPickerCollapseState): Modifier =
    pointerInput(state) {
        awaitEachGesture {
            // Finalパスは子のMainパス（クリック・スクロールの処理）の後に届く。
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Final)
            if (down.isConsumed || state.startedInside(down.id)) return@awaitEachGesture
            val slop = viewConfiguration.touchSlop
            while (true) {
                val change = awaitPointerEvent(PointerEventPass.Final).changes
                    .firstOrNull { it.id == down.id } ?: return@awaitEachGesture
                if (change.isConsumed || (change.position - down.position).getDistance() > slop) return@awaitEachGesture
                if (change.changedToUp()) {
                    state.collapseAll()
                    return@awaitEachGesture
                }
            }
        }
    }

/**
 * 学年と組・コースを選ぶ所属ピッカー。各ボックスはタップすると同じコンテナのまま
 * 縦に伸びてホイールへ変形する。値はスクロールの静止または項目タップでのみ確定し、
 * [onSelectionChange] には常に [NittcAffiliationSelection] の有効な状態だけを渡す。
 * 保存は呼び出し側の確定操作に任せる。[collapseState] を渡すと外側タップで折りたたむ。
 */
@Composable
internal fun NittcAffiliationPicker(
    selection: NittcAffiliationSelection,
    onSelectionChange: (NittcAffiliationSelection) -> Unit,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    collapseState: AffiliationPickerCollapseState? = null
) {
    val reducedMotion = rememberReducedMotion()
    val motion = MaterialTheme.motionScheme
    val spatialFloat: AnimationSpec<Float> = if (reducedMotion) snap() else motion.defaultSpatialSpec()
    var gradeExpanded by rememberSaveable { mutableStateOf(false) }
    var classExpanded by rememberSaveable { mutableStateOf(false) }
    // 折りたたみは表示状態だけを戻し、選択値や保存済みの所属は変更しない。
    if (collapseState != null) {
        val token = remember { Any() }
        DisposableEffect(collapseState, token) {
            collapseState.register(token) { gradeExpanded = false; classExpanded = false }
            onDispose { collapseState.unregister(token) }
        }
    }
    val insideTracking = if (collapseState == null) Modifier else Modifier.pointerInput(collapseState) {
        awaitEachGesture {
            collapseState.markInside(awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial).id)
        }
    }
    val gradeProgress by animateFloatAsState(if (gradeExpanded) 1f else 0f, spatialFloat, label = "gradeExpansion")
    val classProgress by animateFloatAsState(if (classExpanded) 1f else 0f, spatialFloat, label = "classExpansion")
    val latest by rememberUpdatedState(selection)
    val latestOnChange by rememberUpdatedState(onSelectionChange)

    val valueStyle = MaterialTheme.typography.headlineSmall
    val itemHeight = wheelItemHeight(valueStyle)
    val labelStyle = MaterialTheme.typography.labelMedium
    val isFirstYear = selection.isFirstYear

    val gradeLabel = stringResource(R.string.nittc_grade)
    val classLabel = stringResource(if (isFirstYear) R.string.nittc_class_group else R.string.nittc_course)
    val gradeDescriptions = NittcAffiliationSelection.GRADES.map { stringResource(R.string.nittc_grade_value, it) }

    val itemPx = with(LocalDensity.current) { itemHeight.toPx() }
    Row(modifier.fillMaxWidth().then(insideTracking), verticalAlignment = Alignment.Top) {
        Column(Modifier.weight(1f).alignSelectedRow(itemPx, { gradeProgress }, { classProgress }), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(gradeLabel, style = labelStyle, maxLines = 1, overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            MorphingWheelPicker(
                label = gradeLabel,
                options = NittcAffiliationSelection.GRADES.map(Int::toString),
                optionDescriptions = gradeDescriptions,
                optionsKey = "grade",
                selectedIndex = selection.grade - 1,
                expanded = gradeExpanded,
                progress = { gradeProgress },
                enabled = enabled,
                reducedMotion = reducedMotion,
                itemHeight = itemHeight,
                valueStyle = valueStyle,
                labelsMoveUp = true,
                onExpandedChange = { gradeExpanded = it },
                onSelect = { latestOnChange(latest.withGrade(NittcAffiliationSelection.GRADES.first + it)) }
            )
        }
        // ハイフンの有無にかかわらず左右のボックス間に余白を残し、ハイフンは中央に置く。
        Spacer(Modifier.width(6.dp))
        AnimatedVisibility(
            visible = isFirstYear,
            enter = expandHorizontally(if (reducedMotion) snap() else motion.defaultSpatialSpec()) +
                fadeIn(if (reducedMotion) snap() else motion.defaultEffectsSpec()),
            exit = shrinkHorizontally(if (reducedMotion) snap() else motion.defaultSpatialSpec()) +
                fadeOut(if (reducedMotion) snap() else motion.fastEffectsSpec()),
            label = "affiliationHyphen"
        ) {
            AffiliationHyphen(labelStyle, valueStyle, itemHeight) { max(gradeProgress, classProgress) }
        }
        Spacer(Modifier.width(6.dp))
        Column(Modifier.weight(1f).alignSelectedRow(itemPx, { classProgress }, { gradeProgress }),
            verticalArrangement = Arrangement.spacedBy(4.dp)) {
            AnimatedContent(
                targetState = classLabel,
                transitionSpec = { verticalSwap(isFirstYear, reducedMotion, motion) },
                label = "affiliationClassLabel"
            ) { text ->
                Text(text, style = labelStyle, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.fillMaxWidth())
            }
            MorphingWheelPicker(
                label = classLabel,
                options = selection.classOptions,
                optionDescriptions = selection.classOptions,
                optionsKey = isFirstYear,
                selectedIndex = selection.selectedClassIndex,
                expanded = classExpanded,
                progress = { classProgress },
                enabled = enabled,
                reducedMotion = reducedMotion,
                itemHeight = itemHeight,
                valueStyle = valueStyle,
                labelsMoveUp = isFirstYear,
                stateText = selection.classId,
                onExpandedChange = { classExpanded = it },
                onSelect = { latestOnChange(latest.withClassIndex(it)) }
            )
        }
    }
}

/**
 * 片方だけ展開しているとき、折りたたまれた側をラベルごと下げて選択行の高さを揃える。
 * これにより「1 - 3」の並びが展開中も一直線に保たれる。
 */
private fun Modifier.alignSelectedRow(itemPx: Float, own: () -> Float, other: () -> Float): Modifier = layout { measurable, constraints ->
    val drop = (2f * itemPx * (max(own(), other()) - own())).coerceAtLeast(0f).roundToInt()
    val placeable = measurable.measure(constraints.offset(vertical = -drop))
    layout(placeable.width, constraints.constrainHeight(placeable.height + drop)) { placeable.place(0, drop) }
}

/** 1年の「1 - 3」表記用。左右の選択行と同じ高さに置く。 */
@Composable
private fun AffiliationHyphen(labelStyle: TextStyle, valueStyle: TextStyle, itemHeight: Dp, maxProgress: () -> Float) {
    val density = LocalDensity.current
    val itemPx = with(density) { itemHeight.toPx() }
    Column(Modifier.width(28.dp).clearAndSetSemantics {}, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        // ラベル行と同じ高さを確保し、ボックスと縦位置を揃える。
        Text(" ", style = labelStyle, maxLines = 1)
        Box(
            Modifier.fillMaxWidth().layout { measurable, constraints ->
                // 展開中のホイールと同じ高さに伸ばし、中央＝選択行にハイフンを置く。
                val height = (itemPx * (1f + (WheelVisibleRows - 1) * maxProgress().coerceAtLeast(0f))).roundToInt()
                val placeable = measurable.measure(constraints.copy(minHeight = height, maxHeight = height))
                layout(placeable.width, height) { placeable.place(0, 0) }
            },
            contentAlignment = Alignment.Center
        ) {
            Text("-", style = valueStyle, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        }
    }
}

/**
 * 選択ボックス自体が縦に伸びてホイールになるピッカー。
 * 折りたたみ時は中央の1行だけを見せ、展開時は同じ項目列をクリップ範囲の拡大で見せる。
 */
@Composable
private fun MorphingWheelPicker(
    label: String,
    options: List<String>,
    optionDescriptions: List<String>,
    optionsKey: Any,
    selectedIndex: Int?,
    expanded: Boolean,
    progress: () -> Float,
    enabled: Boolean,
    reducedMotion: Boolean,
    itemHeight: Dp,
    valueStyle: TextStyle,
    labelsMoveUp: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    onSelect: (Int) -> Unit,
    stateText: String? = selectedIndex?.let { optionDescriptions.getOrNull(it) }
) {
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val itemPx = with(density) { itemHeight.toPx() }
    val colors = MaterialTheme.colorScheme
    val motion = MaterialTheme.motionScheme
    val settleSpec: AnimationSpec<Float> = if (reducedMotion) snap() else motion.defaultSpatialSpec()
    val effectsSpec: AnimationSpec<Float> = if (reducedMotion) snap() else motion.defaultEffectsSpec()
    val decay = rememberSplineBasedDecay<Float>()

    val count = options.size
    val position = remember { Animatable((selectedIndex ?: 0).toFloat()) }
    val drag = remember { WheelDragHolder() }
    val currentCount by rememberUpdatedState(count)
    val currentItemPx by rememberUpdatedState(itemPx)
    val currentKey by rememberUpdatedState(optionsKey)
    val currentOnSelect by rememberUpdatedState(onSelect)
    val presence by animateFloatAsState(if (selectedIndex != null) 1f else 0f, effectsSpec, label = "wheelValuePresence")

    // 項目タップ・フリングの静止位置へ移動し、途中で別操作や選択肢の切替に割り込まれなかった場合だけ確定する。
    fun settle(target: Int, velocity: Float = 0f) {
        val key = currentKey
        scope.launch {
            position.animateTo(target.toFloat(), settleSpec, initialVelocity = velocity)
            if (key == currentKey && target in 0 until currentCount) currentOnSelect(target)
        }
    }

    // 外部からの選択変更（学年切替による組・コースの復元など）へ追従する。ドラッグ中は指を優先する。
    LaunchedEffect(optionsKey, selectedIndex) {
        if (drag.active) return@LaunchedEffect
        val last = (count - 1).coerceAtLeast(0)
        val target = (selectedIndex ?: position.value.roundToInt()).coerceIn(0, last).toFloat()
        if (position.value != target || position.isRunning) position.animateTo(target, settleSpec)
    }
    // 無効化されたら操作途中の状態を残さない。
    LaunchedEffect(enabled) { if (!enabled) drag.active = false }

    val draggableState = rememberDraggableState { delta ->
        val last = (currentCount - 1).coerceAtLeast(0).toFloat()
        val step = -delta / currentItemPx
        val outward = (drag.value <= 0f && step < 0f) || (drag.value >= last && step > 0f)
        drag.value = (drag.value + if (outward) step * WheelOverscrollResistance else step)
            .coerceIn(-WheelOverscrollLimit, last + WheelOverscrollLimit)
        val next = drag.value
        scope.launch { position.snapTo(next) }
    }

    val expandLabel = stringResource(R.string.nittc_picker_expand)
    val collapseLabel = stringResource(R.string.nittc_picker_collapse)
    val placeholder = stringResource(R.string.nittc_select)
    val containerShape = MaterialTheme.shapes.medium
    val expandedShape = MaterialTheme.shapes.extraLarge
    val bandColor = colors.secondaryContainer
    val contentAlpha = if (enabled) 1f else 0.38f

    Box(
        Modifier
            .fillMaxWidth()
            .layout { measurable, constraints ->
                val p = progress().coerceAtLeast(0f)
                val height = (itemPx * (1f + (WheelVisibleRows - 1) * p)).roundToInt()
                val placeable = measurable.measure(constraints.copy(minHeight = height, maxHeight = height))
                layout(placeable.width, height) { placeable.place(0, 0) }
            }
            .graphicsLayer {
                val p = progress().coerceIn(0f, 1f)
                val collapsed = containerShape.topStart.toPx(size, this).coerceAtMost(itemPx / 2f)
                val open = expandedShape.topStart.toPx(size, this).coerceAtMost(itemPx)
                shape = RoundedCornerShape(lerp(collapsed, open, p))
                clip = true
            }
            .background(colors.surfaceContainerHighest)
            .semantics {
                contentDescription = label
                stateDescription = stateText ?: placeholder
                if (expanded && enabled) customActions = listOf(CustomAccessibilityAction(collapseLabel) {
                    onExpandedChange(false); true
                })
            }
            .then(
                if (expanded) Modifier
                else Modifier.clickable(enabled = enabled, onClickLabel = expandLabel, role = Role.Button) { onExpandedChange(true) }
            )
            .draggable(
                state = draggableState,
                orientation = Orientation.Vertical,
                enabled = enabled && expanded,
                startDragImmediately = position.isRunning,
                onDragStarted = {
                    drag.value = position.value
                    drag.active = true
                },
                onDragStopped = { velocity ->
                    if (!drag.active) return@draggable
                    drag.active = false
                    val projected = decay.calculateTargetValue(0f, -velocity) / currentItemPx
                    val target = wheelSnapIndex(drag.value, projected, currentCount)
                    settle(target, wheelSettleVelocity(-velocity / currentItemPx, target, currentCount))
                }
            )
            .drawBehind {
                val p = progress().coerceIn(0f, 1f)
                if (p <= 0f) return@drawBehind
                val inset = 6.dp.toPx()
                val top = size.height / 2f - itemPx / 2f + inset / 2f
                val bandHeight = itemPx - inset
                drawRoundRect(
                    // 未選択のうちは中央行を確定済みと誤認させないよう控えめにする。
                    color = bandColor, alpha = p * lerp(0.35f, 1f, presence),
                    topLeft = Offset(inset, top), size = Size(size.width - inset * 2f, bandHeight),
                    cornerRadius = CornerRadius(bandHeight / 2f)
                )
            }
    ) {
        val labelEndPadding = 36.dp
        options.forEachIndexed { index, text ->
            key(index) {
                val itemModifier = if (expanded && enabled) Modifier.selectable(
                    selected = index == selectedIndex,
                    role = Role.RadioButton,
                    onClick = {
                        val centered = !position.isRunning && !drag.active && position.value.roundToInt() == index
                        if (centered) {
                            if (selectedIndex != index) currentOnSelect(index)
                            onExpandedChange(false)
                        } else settle(index)
                    }
                ).semantics { contentDescription = optionDescriptions.getOrElse(index) { text } }
                else Modifier.clearAndSetSemantics {}
                Box(
                    // タップ領域も項目と一緒に動かすため、offsetを入力処理より先に置く。
                    Modifier
                        .offset {
                            val p = progress().coerceAtLeast(0f)
                            val height = itemPx * (1f + (WheelVisibleRows - 1) * p)
                            val y = height / 2f - itemPx / 2f + (index - position.value) * itemPx
                            IntOffset(0, y.roundToInt())
                        }
                        .fillMaxWidth()
                        .height(itemHeight)
                        // 押下時の波紋を選択帯と同じ形に収める。
                        .padding(horizontal = 6.dp, vertical = 3.dp)
                        .clip(RoundedCornerShape(percent = 50))
                        .then(itemModifier)
                        .padding(start = 6.dp, end = labelEndPadding - 6.dp),
                    contentAlignment = Alignment.Center
                ) {
                    AnimatedContent(
                        targetState = text,
                        transitionSpec = { verticalSwap(labelsMoveUp, reducedMotion, motion) },
                        label = "wheelOptionLabel"
                    ) { value ->
                        BasicText(
                            value,
                            style = valueStyle.copy(textAlign = TextAlign.Center),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            color = ColorProducer {
                                val emphasis = 1f - abs(index - position.value).coerceAtMost(1f)
                                val strong = lerp(colors.onSurface, colors.onSecondaryContainer, progress().coerceIn(0f, 1f) * presence)
                                lerp(colors.onSurfaceVariant, strong, emphasis)
                            },
                            modifier = Modifier.fillMaxWidth().graphicsLayer {
                                val emphasis = 1f - abs(index - position.value).coerceAtMost(1f)
                                val scale = lerp(0.72f, 1f, emphasis)
                                scaleX = scale; scaleY = scale
                                // 未選択時は展開に合わせて選択肢を出す。
                                alpha = contentAlpha * lerp(0.5f, 1f, emphasis) *
                                    max(presence, progress().coerceIn(0f, 1f))
                            }
                        )
                    }
                }
            }
        }
        // 未選択の折りたたみ表示。展開に合わせて選択肢へ置き換わる。
        Box(
            Modifier.fillMaxWidth().height(itemHeight).padding(start = 12.dp, end = labelEndPadding)
                .graphicsLayer { alpha = contentAlpha * (1f - presence) * (1f - progress().coerceIn(0f, 1f)) }
                .clearAndSetSemantics {},
            contentAlignment = Alignment.Center
        ) {
            BasicText(
                placeholder,
                style = MaterialTheme.typography.titleMedium.copy(textAlign = TextAlign.Center),
                maxLines = 1, overflow = TextOverflow.Ellipsis,
                color = ColorProducer { colors.onSurfaceVariant },
                modifier = Modifier.fillMaxWidth()
            )
        }
        // 装飾用の矢印。展開に合わせて回転し、選択帯の上でも読めるよう描画時に色を補間する。
        val arrowPainter = rememberVectorPainter(Icons.Rounded.KeyboardArrowDown)
        Box(
            Modifier
                .align(Alignment.TopEnd)
                .offset {
                    val p = progress().coerceAtLeast(0f)
                    val height = itemPx * (1f + (WheelVisibleRows - 1) * p)
                    IntOffset(0, (height / 2f - 12.dp.toPx()).roundToInt())
                }
                .padding(end = 10.dp)
                .size(24.dp)
                .graphicsLayer {
                    rotationZ = 180f * progress().coerceIn(0f, 1f)
                    alpha = contentAlpha
                }
                .drawBehind {
                    val onBand = progress().coerceIn(0f, 1f) * presence
                    val tint = lerp(colors.onSurfaceVariant, colors.onSecondaryContainer, onBand)
                    with(arrowPainter) { draw(size, colorFilter = ColorFilter.tint(tint)) }
                }
        )
    }
}

private class WheelDragHolder {
    var value = 0f
    var active = false
}

/** 選択肢・ラベルの差し替えを縦方向の入れ替わりで見せる。 */
private fun verticalSwap(up: Boolean, reducedMotion: Boolean, motion: MotionScheme): ContentTransform {
    if (reducedMotion) return ContentTransform(fadeIn(snap()), fadeOut(snap()), sizeTransform = SizeTransform(clip = false))
    val direction = if (up) 1 else -1
    return ContentTransform(
        targetContentEnter = slideInVertically(motion.defaultSpatialSpec()) { it * direction / 2 } + fadeIn(motion.defaultEffectsSpec()),
        initialContentExit = slideOutVertically(motion.defaultSpatialSpec()) { -it * direction / 2 } + fadeOut(motion.fastEffectsSpec()),
        sizeTransform = SizeTransform(clip = false)
    )
}

/** 文字倍率に追従し、最低でもタッチターゲットの高さを確保する。 */
@Composable
private fun wheelItemHeight(style: TextStyle): Dp {
    val density = LocalDensity.current
    val lineHeight = if (style.lineHeight.isSpecified) style.lineHeight else (style.fontSize.value * 1.3f).sp
    return with(density) { maxOf(56.dp, lineHeight.toDp() + 20.dp) }
}

@Composable
private fun rememberReducedMotion(): Boolean = remember { !ValueAnimator.areAnimatorsEnabled() }
