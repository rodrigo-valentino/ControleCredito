package com.controlecredito.feature.reports

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.controlecredito.core.common.InputParser
import com.controlecredito.core.common.formatBrl
import com.controlecredito.domain.audit.AuditCategory
import com.controlecredito.domain.audit.AuditHistory
import com.controlecredito.domain.report.GeneralReport
import com.controlecredito.domain.report.PeriodFilter
import com.controlecredito.domain.report.PersonReport
import com.controlecredito.domain.report.StatementKind
import com.controlecredito.ui.components.DatePickerField
import com.controlecredito.ui.components.EmptyContent
import com.controlecredito.ui.components.ErrorContent
import com.controlecredito.ui.components.LoadingContent
import com.controlecredito.ui.components.MoneyText
import com.controlecredito.ui.components.PersonSelector
import com.controlecredito.ui.components.SectionHeader
import java.time.YearMonth

@Composable
fun ReportsScreen(contentPadding: PaddingValues, viewModel: ReportsViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableStateOf(0) }

    Column(Modifier.fillMaxSize().padding(contentPadding)) {
        Text(
            "Relatórios",
            style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier.padding(start = 16.dp, top = 12.dp, bottom = 4.dp)
        )
        Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(tab == 0, { tab = 0 }, label = { Text("Geral") })
            FilterChip(tab == 1, { tab = 1 }, label = { Text("Por cliente") })
        }
        if (tab == 0) {
            GeneralTab(state, viewModel::setFilter, viewModel::setCustomStart, viewModel::setCustomEnd, viewModel::retryGeneral)
        } else {
            PersonTab(state, viewModel::select)
        }
    }
}

@Composable
private fun GeneralTab(
    state: ReportsUiState,
    onFilter: (PeriodFilter) -> Unit,
    onStart: (String) -> Unit,
    onEnd: (String) -> Unit,
    onRetry: () -> Unit
) {
    Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            PeriodFilter.entries.forEach { f -> FilterChip(state.filter == f, { onFilter(f) }, label = { Text(f.label) }) }
        }
        if (state.filter == PeriodFilter.CUSTOM) {
            DatePickerField(state.customStart, onStart, label = "De")
            DatePickerField(state.customEnd, onEnd, label = "Até")
            if (state.period == null) {
                Text(
                    "Informe um período válido (início não pode ser depois do fim).",
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
        when {
            state.period == null -> Unit
            state.generalError != null -> ErrorContent(state.generalError, onRetry = onRetry)
            state.isLoadingGeneral -> LoadingContent(message = "Calculando indicadores...")
            state.general == null || state.general.totalLoanCount == 0 -> EmptyContent("Nenhum empréstimo cadastrado ainda")
            else -> GeneralContent(state.general)
        }
    }
}

@Composable
private fun GeneralContent(r: GeneralReport) {
    ReportCard {
        SectionHeader("Posição atual (hoje)")
        MoneyLine("Principal ainda em aberto", r.principalOpenCents)
        MoneyLine("Juros pendentes", r.interestPendingCents)
        Line("Valores vencidos", "${r.overdueCents.formatBrl()} (${r.overdueCount})", highlight = r.overdueCount > 0)
        Line("Empréstimos ativos", "${r.activeLoanCount} de ${r.totalLoanCount}")
    }
    ReportCard {
        SectionHeader("No período ${InputParser.formatDate(r.period.start)} – ${InputParser.formatDate(r.period.end)}")
        Line("Principal emprestado", "${r.totalLoanedCents.formatBrl()} (${r.loanCountInPeriod})")
        MoneyLine("Juros recebidos", r.interestReceivedCents)
        MoneyLine("Principal recebido", r.principalReceivedCents)
        MoneyLine("Total de recebimentos", r.totalReceivedCents, highlightPrimary = true)
        Line("Previsto para receber", "${r.plannedCents.formatBrl()} (${r.plannedCount})")
    }
    ReportCard {
        SectionHeader("Evolução mensal")
        if (r.monthly.isEmpty()) Text("Sem movimentações no período.", style = MaterialTheme.typography.bodySmall)
        else {
            val max = r.monthly.maxOf { maxOf(it.loanedCents, it.receivedCents) }.coerceAtLeast(1L)
            r.monthly.forEach { m ->
                Text(monthLabel(m.month), style = MaterialTheme.typography.titleSmall)
                MoneyLine("Emprestado", m.loanedCents)
                Bar(m.loanedCents.toFloat() / max, MaterialTheme.colorScheme.secondary)
                Line(
                    "Recebido (juros ${m.interestReceivedCents.formatBrl()} + principal ${m.principalReceivedCents.formatBrl()})",
                    m.receivedCents.formatBrl()
                )
                Bar(m.receivedCents.toFloat() / max, MaterialTheme.colorScheme.primary)
            }
        }
    }
}

@Composable
private fun PersonTab(state: ReportsUiState, onSelect: (Long) -> Unit) {
    Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (state.persons.isEmpty()) {
            EmptyContent("Nenhum cliente cadastrado")
            return@Column
        }
        PersonSelector(
            persons = state.persons,
            selectedPersonId = state.selectedPersonId,
            onSelect = onSelect,
            label = "Consultar histórico financeiro do cliente"
        )
        state.personError?.let { ErrorContent(it) }
        state.personReport?.let { PersonDetails(it) }
    }
}

@Composable
private fun PersonDetails(r: PersonReport) {
    var category by rememberSaveable { mutableStateOf<String?>(null) }
    ReportCard {
        SectionHeader("Resumo de ${r.name}")
        MoneyLine("Total emprestado", r.loanedCents)
        MoneyLine("Total amortizado", r.amortizedCents)
        MoneyLine("Principal restante", r.principalRemainingCents, highlightPrimary = true)
        MoneyLine("Juros recebidos", r.interestReceivedCents)
        MoneyLine("Juros pendentes", r.interestPendingCents)
        Line("Renegociações", r.renegotiationCount.toString())
    }
    ReportCard {
        SectionHeader("Extrato")
        if (r.statement.isEmpty()) Text("Sem movimentações.", style = MaterialTheme.typography.bodySmall)
        r.statement.forEach { s ->
            val kind = when (s.kind) {
                StatementKind.LOAN -> "Empréstimo"
                StatementKind.INTEREST -> "Juros recebidos"
                StatementKind.PRINCIPAL -> "Principal recebido"
            } + if (s.reversed) " (estornado)" else ""
            Line("${InputParser.formatDate(s.date)} — $kind", s.amountCents.formatBrl())
            Text(
                "Saldo de principal: ${s.principalBalanceCents.formatBrl()}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
    ReportCard {
        SectionHeader("Histórico de vencimentos")
        if (r.dueHistory.isEmpty()) Text("Sem vencimentos.", style = MaterialTheme.typography.bodySmall)
        r.dueHistory.forEach { d ->
            val status = when (d.status) { "PAID" -> "Quitado"; "PARTIAL" -> "Parcial"; else -> "Pendente" }
            Line("${InputParser.formatDate(d.dueDate)} — $status", "${d.paidCents.formatBrl()} de ${d.expectedCents.formatBrl()}")
        }
    }
    ReportCard {
        SectionHeader("Histórico de alterações")
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            FilterChip(category == null, { category = null }, label = { Text("Todos") })
            AuditCategory.entries.forEach { c -> FilterChip(category == c.name, { category = c.name }, label = { Text(c.label) }) }
        }
        val shown = AuditHistory.filter(r.history, category?.let { AuditCategory.valueOf(it) })
        if (shown.isEmpty()) Text("Nenhum registro.", style = MaterialTheme.typography.bodySmall)
        shown.forEach { h ->
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Text("${InputParser.formatMillis(h.atMillis)} — ${h.title}", style = MaterialTheme.typography.titleSmall)
            if (h.detail.isNotBlank()) Text(h.detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun ReportCard(content: @Composable () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) { content() }
    }
}

@Composable
private fun MoneyLine(label: String, cents: Long, highlightPrimary: Boolean = false) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, Modifier.weight(1f).padding(end = 8.dp), style = MaterialTheme.typography.bodyMedium)
        MoneyText(
            cents = cents,
            style = MaterialTheme.typography.bodyMedium,
            color = if (highlightPrimary) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            fontWeight = if (highlightPrimary) FontWeight.Bold else FontWeight.Medium
        )
    }
}

@Composable
private fun Line(label: String, value: String, highlight: Boolean = false) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, Modifier.weight(1f).padding(end = 8.dp), style = MaterialTheme.typography.bodyMedium)
        Text(
            value,
            style = MaterialTheme.typography.bodyMedium,
            color = if (highlight) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
private fun Bar(fraction: Float, color: androidx.compose.ui.graphics.Color) {
    Box(
        Modifier
            .fillMaxWidth(fraction.coerceIn(0.02f, 1f))
            .height(8.dp)
            .clip(RoundedCornerShape(999.dp))
            .background(color)
    )
}

private fun monthLabel(m: YearMonth) = "${m.monthValue.toString().padStart(2, '0')}/${m.year}"
