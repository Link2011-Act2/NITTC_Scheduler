package jp.linkserver.nittcsc.ui

import androidx.annotation.DrawableRes
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import jp.linkserver.nittcsc.R
import jp.linkserver.nittcsc.data.SchedulerUsageMode

/** 初期設定の学校選択。カードを押すとそのまま次の手順へ進む。 */
@Composable
internal fun SetupSchoolChoices(enabled: Boolean, migration: Boolean = false, onSelect: (SchedulerUsageMode) -> Unit) {
    val colors = MaterialTheme.colorScheme
    EqualHeightColumn(spacing = 12.dp) {
        SetupSchoolCard(R.drawable.ic_symbol_raven, stringResource(R.string.setup_school_nittc),
            colors.primaryContainer, colors.onPrimaryContainer, enabled,
            if (migration) stringResource(R.string.migration_nittc_features) else null) { onSelect(SchedulerUsageMode.NITTC) }
        SetupSchoolCard(R.drawable.ic_symbol_school, stringResource(R.string.setup_school_other),
            colors.secondaryContainer, colors.onSecondaryContainer, enabled,
            if (migration) stringResource(R.string.migration_other_features) else null) { onSelect(SchedulerUsageMode.GENERIC) }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SetupSchoolCard(
    @DrawableRes icon: Int,
    label: String,
    containerColor: Color,
    contentColor: Color,
    enabled: Boolean,
    description: String?,
    onClick: () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    // 押している間は角を少し締めて縮め、M3Eのボタンと同じ感触にする。
    val corner by animateDpAsState(if (pressed) 20.dp else 32.dp,
        MaterialTheme.motionScheme.fastSpatialSpec(), label = "school-card-corner")
    val scale by animateFloatAsState(if (pressed) 0.98f else 1f,
        MaterialTheme.motionScheme.fastSpatialSpec(), label = "school-card-scale")
    Card(
        onClick = onClick,
        enabled = enabled,
        interactionSource = interaction,
        shape = RoundedCornerShape(corner),
        colors = CardDefaults.cardColors(containerColor = containerColor, contentColor = contentColor,
            disabledContainerColor = containerColor.copy(alpha = 0.38f),
            disabledContentColor = contentColor.copy(alpha = 0.38f)),
        modifier = Modifier.fillMaxWidth().graphicsLayer { scaleX = scale; scaleY = scale }
            .semantics { role = Role.Button }
    ) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 112.dp).padding(horizontal = 24.dp, vertical = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            Icon(painterResource(icon), contentDescription = null, modifier = Modifier.size(48.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(label, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
                if (description != null) Text(description, style = MaterialTheme.typography.bodyMedium)
            }
            Icon(painterResource(R.drawable.ic_symbol_arrow_forward), contentDescription = null,
                modifier = Modifier.size(28.dp))
        }
    }
}

/** 文字倍率が大きく一方だけ折り返しても、カードの高さをそろえる。 */
@Composable
private fun EqualHeightColumn(spacing: androidx.compose.ui.unit.Dp, content: @Composable () -> Unit) {
    Layout(content, Modifier.fillMaxWidth()) { measurables, constraints ->
        val width = constraints.maxWidth
        val height = measurables.maxOf { it.maxIntrinsicHeight(width) }
        val placeables = measurables.map { it.measure(Constraints.fixed(width, height)) }
        val gap = spacing.roundToPx()
        layout(width, placeables.sumOf { it.height } + gap * (placeables.size - 1).coerceAtLeast(0)) {
            var y = 0
            placeables.forEach { it.placeRelative(0, y); y += it.height + gap }
        }
    }
}
