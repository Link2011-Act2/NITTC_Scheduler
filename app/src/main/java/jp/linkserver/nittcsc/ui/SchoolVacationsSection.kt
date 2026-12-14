package jp.linkserver.nittcsc.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import jp.linkserver.nittcsc.R
import jp.linkserver.nittcsc.data.LongBreakEntity
import jp.linkserver.nittcsc.data.isValid
import jp.linkserver.nittcsc.data.schoolVacationType
import jp.linkserver.nittcsc.data.SchoolVacationEntity
import jp.linkserver.nittcsc.data.SchoolVacationPeriod
import jp.linkserver.nittcsc.ui.theme.appInsetContainerColor
import java.time.LocalDate

private data class BreakItem(
    val period: SchoolVacationPeriod,
    val manual: LongBreakEntity? = null,
    val official: SchoolVacationEntity? = null
)

@Composable
internal fun BreakCards(
    manual: List<LongBreakEntity>, official: List<SchoolVacationEntity>, showWeekday: Boolean,
    onSave: (LongBreakEntity?, String, LocalDate, LocalDate) -> Unit,
    onDelete: (LongBreakEntity) -> Unit,
    onChange: (SchoolVacationEntity, SchoolVacationPeriod?) -> Unit
) {
    val spring = stringResource(R.string.break_spring)
    val summer = stringResource(R.string.break_summer)
    val winter = stringResource(R.string.break_winter)
    val items = remember(manual, official, spring, summer, winter) {
        (manual.map {
            BreakItem(SchoolVacationPeriod(it.name, it.startDate, it.endDate, it.endDate, null), manual = it)
        } + official.mapNotNull { event ->
            val period = event.local ?: return@mapNotNull null
            val name = if (period.name != event.base.name) period.name else when (schoolVacationType(period.name)) {
                "spring", "year_end" -> spring
                "summer" -> summer
                "winter" -> winter
                else -> period.name
            }
            BreakItem(period.copy(name = name), official = event)
        })
            .sortedBy { it.period.start }
    }
    var editing by remember { mutableStateOf<BreakItem?>(null) }
    if (items.isEmpty()) {
        Text(stringResource(R.string.label_not_registered), color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    for (item in items) key(item.manual?.id, item.official?.id) {
        val period = item.period
        val end = period.end?.format(abDateFormatter)
            ?: stringResource(R.string.break_estimated_month, period.displayEndMonth)
        Card(
            onClick = { editing = item },
            colors = CardDefaults.cardColors(containerColor = appInsetContainerColor(standardColor = MaterialTheme.colorScheme.surface))
        ) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("${period.name}: ${period.start.format(abDateFormatter)} - $end",
                    Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis)
                IconButton(onClick = {
                    if (item.manual != null) onDelete(item.manual) else onChange(requireNotNull(item.official), null)
                }) {
                    Icon(Icons.Filled.Delete, contentDescription = stringResource(R.string.btn_delete))
                }
            }
        }
    }
    editing?.takeIf { it in items }?.let { item ->
        val period = item.period
        AddBreakDialog(
            showWeekdayOnDates = showWeekday, editing = true,
            initialName = period.name, initialStart = period.start, initialEnd = period.confirmedThrough,
            estimatedEndMonth = period.displayEndMonth.takeIf { period.end == null },
            validPeriod = { name, start, end -> item.manual != null || SchoolVacationPeriod(name.trim(), start, end, end, null).isValid() },
            onDismiss = { editing = null },
            onSave = { name, start, end ->
                editing = null
                if (item.manual != null) onSave(item.manual, name.trim(), start, end)
                else {
                    val pending = period.end == null && end == period.confirmedThrough
                    onChange(requireNotNull(item.official), SchoolVacationPeriod(name.trim(), start,
                        end.takeUnless { pending }, end, period.estimatedEndMonth.takeIf { pending }))
                }
            }
        )
    }
}

private val SchoolVacationPeriod.displayEndMonth: Int
    get() = estimatedEndMonth ?: confirmedThrough.plusDays(1).monthValue
