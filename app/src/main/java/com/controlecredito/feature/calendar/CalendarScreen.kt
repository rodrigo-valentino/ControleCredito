package com.controlecredito.feature.calendar

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.controlecredito.core.common.InputParser
import com.controlecredito.core.common.formatBrl
import com.controlecredito.domain.calendar.CalendarEngine
import com.controlecredito.domain.calendar.CalendarMode
import com.controlecredito.domain.calendar.DueItem
import com.controlecredito.domain.calendar.DueStatus
import com.controlecredito.ui.components.BadgeTone
import com.controlecredito.ui.components.EmptyContent
import com.controlecredito.ui.components.ErrorContent
import com.controlecredito.ui.components.LoadingContent
import com.controlecredito.ui.components.MoneyText
import com.controlecredito.ui.components.StatusBadge
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.TextStyle
import java.util.Locale

private val PT = Locale("pt", "BR")

@Composable
fun CalendarScreen(contentPadding: PaddingValues, viewModel: CalendarViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val today = LocalDate.now()

    when {
        state.isLoading -> LoadingContent(Modifier.padding(contentPadding), message = "Carregando agenda...")
        state.errorMessage != null -> ErrorContent(state.errorMessage!!, Modifier.padding(contentPadding), onRetry = viewModel::retry)
        else -> {
            Column(Modifier.fillMaxSize().padding(contentPadding)) {
                Text(
                    "Calendário",
                    style = MaterialTheme.typography.headlineSmall,
                    modifier = Modifier.padding(start = 16.dp, top = 12.dp, bottom = 4.dp)
                )
                Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(CalendarMode.DAY to "Dia", CalendarMode.WEEK to "Semana", CalendarMode.MONTH to "Mês", CalendarMode.LIST to "Lista")
                        .forEach { (m, label) -> FilterChip(state.mode == m, { viewModel.setMode(m) }, label = { Text(label) }) }
                }
                if (state.mode != CalendarMode.LIST) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        TextButton(onClick = { viewModel.step(-1) }) { Text("‹") }
                        Text(title(state.mode, state.anchor), Modifier.weight(1f), textAlign = TextAlign.Center, style = MaterialTheme.typography.titleMedium)
                        TextButton(onClick = { viewModel.step(1) }) { Text("›") }
                        TextButton(onClick = { viewModel.goToday() }) { Text("Hoje") }
                    }
                }
                HorizontalDivider()
                when (state.mode) {
                    CalendarMode.DAY -> DayView(CalendarEngine.forDay(state.items, state.anchor), today)
                    CalendarMode.WEEK -> WeekView(CalendarEngine.forWeek(state.items, state.anchor), today)
                    CalendarMode.MONTH -> MonthView(state.items, YearMonth.from(state.anchor), today) { viewModel.openDay(it) }
                    CalendarMode.LIST -> DueList(CalendarEngine.chronological(state.items), today, showDate = true)
                }
            }
        }
    }
}

private fun title(mode: CalendarMode, anchor: LocalDate): String = when (mode) {
    CalendarMode.DAY -> "${anchor.dayOfWeek.getDisplayName(TextStyle.FULL, PT)}, ${InputParser.formatDate(anchor)}"
    CalendarMode.WEEK -> CalendarEngine.weekRange(anchor).let { "${InputParser.formatDate(it.start)} – ${InputParser.formatDate(it.end)}" }
    CalendarMode.MONTH -> "${anchor.month.getDisplayName(TextStyle.FULL, PT)} de ${anchor.year}"
    CalendarMode.LIST -> "Vencimentos em aberto"
}

@Composable
private fun DayView(items: List<DueItem>, today: LocalDate) {
    if (items.isEmpty()) EmptyContent("Nenhum vencimento neste dia") else DueList(items, today, showDate = false)
}

@Composable
private fun WeekView(days: Map<LocalDate, List<DueItem>>, today: LocalDate) {
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        days.forEach { (day, list) ->
            item(key = day.toString()) {
                Text(
                    "${day.dayOfWeek.getDisplayName(TextStyle.SHORT, PT)} ${InputParser.formatDate(day)}",
                    style = MaterialTheme.typography.titleSmall,
                    color = if (day == today) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                )
            }
            if (list.isEmpty()) item(key = "e$day") { Text("—", color = MaterialTheme.colorScheme.onSurfaceVariant) }
            else items(list, key = { "${day}_${it.loanId}_${it.periodId}_${it.kind}" }) { DueRowCard(it, today, showDate = false) }
        }
    }
}

@Composable
private fun MonthView(items: List<DueItem>, month: YearMonth, today: LocalDate, onDay: (LocalDate) -> Unit) {
    val byDay = CalendarEngine.forMonth(items, month)
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp)) {
            CalendarEngine.monthGrid(month).first().indices.forEach { i ->
                val d = java.time.DayOfWeek.of(((CalendarEngine.DEFAULT_WEEK_START.value - 1 + i) % 7) + 1)
                Text(d.getDisplayName(TextStyle.NARROW, PT), Modifier.weight(1f), textAlign = TextAlign.Center, style = MaterialTheme.typography.labelSmall)
            }
        }
        CalendarEngine.monthGrid(month).forEach { week ->
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
                week.forEach { day ->
                    Box(Modifier.weight(1f).padding(2.dp), contentAlignment = Alignment.Center) {
                        if (day != null) {
                            val n = byDay[day]?.size ?: 0
                            Column(
                                Modifier.fillMaxWidth().clickable { onDay(day) }.padding(vertical = 4.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    day.dayOfMonth.toString(),
                                    color = if (day == today) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                    fontWeight = if (day == today) FontWeight.Bold else FontWeight.Normal,
                                    style = MaterialTheme.typography.bodyMedium
                                )
                                Text(if (n > 0) "● $n" else " ", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                }
            }
        }
        HorizontalDivider(Modifier.padding(top = 6.dp))
        if (byDay.isEmpty()) EmptyContent("Nenhum vencimento neste mês")
        else DueList(byDay.values.flatten(), today, showDate = true)
    }
}

@Composable
private fun DueList(list: List<DueItem>, today: LocalDate, showDate: Boolean) {
    if (list.isEmpty()) { EmptyContent("Nenhum vencimento em aberto"); return }
    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items(list, key = { "${it.dueDate}_${it.loanId}_${it.periodId}_${it.kind}" }) {
            DueRowCard(it, today, showDate)
        }
    }
}

@Composable
private fun DueRowCard(item: DueItem, today: LocalDate, showDate: Boolean) {
    val status = item.status(today)
    val (label, tone) = when (status) {
        DueStatus.OVERDUE -> "Vencido" to BadgeTone.DANGER
        DueStatus.TODAY -> "Vence hoje" to BadgeTone.WARNING
        DueStatus.UPCOMING -> "A vencer" to BadgeTone.POSITIVE
    }
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(item.personName, style = MaterialTheme.typography.titleSmall)
                Text(
                    item.mode.label + if (showDate) " • ${InputParser.formatDate(item.dueDate)}" else "",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (item.interestCents > 0 && item.principalCents > 0) {
                    Text(
                        "Juros ${item.interestCents.formatBrl()} + principal ${item.principalCents.formatBrl()}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                MoneyText(item.amountCents, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                StatusBadge(text = label, tone = tone)
            }
        }
    }
}
