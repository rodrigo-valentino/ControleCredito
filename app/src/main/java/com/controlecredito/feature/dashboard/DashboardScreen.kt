package com.controlecredito.feature.dashboard

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.controlecredito.core.common.InputParser
import com.controlecredito.domain.calendar.DueItem
import com.controlecredito.domain.calendar.DueStatus
import com.controlecredito.domain.model.ReceiptMode
import com.controlecredito.domain.model.ThemeMode
import com.controlecredito.domain.report.GeneralReport
import com.controlecredito.domain.report.ReportPeriod
import com.controlecredito.ui.components.BadgeTone
import com.controlecredito.ui.components.EmptyContent
import com.controlecredito.ui.components.ErrorContent
import com.controlecredito.ui.components.LoadingContent
import com.controlecredito.ui.components.MoneyText
import com.controlecredito.ui.components.SectionHeader
import com.controlecredito.ui.components.StatusBadge
import com.controlecredito.ui.theme.ControleCreditoTheme
import java.time.LocalDate

@Composable
fun DashboardScreen(
    contentPadding: PaddingValues,
    onAddLoan: () -> Unit,
    onOpenPersons: () -> Unit,
    onOpenLoans: () -> Unit,
    onOpenCalendar: () -> Unit,
    onOpenReports: () -> Unit,
    viewModel: DashboardViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    DashboardContent(
        state = state,
        contentPadding = contentPadding,
        onSearchQueryChange = viewModel::onSearchQueryChange,
        onCycleTheme = viewModel::cycleThemeMode,
        onRetry = viewModel::retry,
        onAddLoan = onAddLoan,
        onOpenPersons = onOpenPersons,
        onOpenLoans = onOpenLoans,
        onOpenCalendar = onOpenCalendar,
        onOpenReports = onOpenReports
    )
}

@Composable
fun DashboardContent(
    state: DashboardUiState,
    contentPadding: PaddingValues,
    onSearchQueryChange: (String) -> Unit,
    onCycleTheme: () -> Unit,
    onRetry: () -> Unit,
    onAddLoan: () -> Unit,
    onOpenPersons: () -> Unit,
    onOpenLoans: () -> Unit,
    onOpenCalendar: () -> Unit,
    onOpenReports: () -> Unit
) {
    when {
        state.isLoading -> LoadingContent(Modifier.padding(contentPadding), message = "Carregando painel...")
        state.errorMessage != null -> ErrorContent(state.errorMessage, Modifier.padding(contentPadding), onRetry = onRetry)
        else -> {
            val report = state.report
            val today = LocalDate.now()
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(contentPadding)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("Controle de Crédito", style = MaterialTheme.typography.headlineSmall)
                        Text(
                            "Carteira offline • ${state.activePersonsCount} cliente(s) ativo(s)",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    OutlinedButton(
                        onClick = onCycleTheme,
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Icon(Icons.Default.Settings, contentDescription = null)
                        Text(
                            text = " ${state.themeMode.label}",
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }

                // Busca global rápida por cliente ou apelido
                OutlinedTextField(
                    value = state.searchQuery,
                    onValueChange = onSearchQueryChange,
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    placeholder = { Text("Buscar cliente por nome ou apelido") },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    trailingIcon = {
                        if (state.searchQuery.isNotEmpty()) {
                            IconButton(onClick = { onSearchQueryChange("") }) {
                                Icon(Icons.Default.Close, contentDescription = "Limpar busca")
                            }
                        }
                    }
                )

                if (state.searchQuery.isNotBlank()) {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
                    ) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Resultados da busca", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                            val matchedClients = state.searchMatchingClients
                            val matchedLoans = state.searchMatchingLoans
                            if (matchedClients.isEmpty() && matchedLoans.isEmpty()) {
                                Text(
                                    "Nenhum cliente ou empréstimo encontrado para \"${state.searchQuery.trim()}\".",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            } else {
                                matchedClients.forEach { summary ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { if (summary.hasLoans) onOpenLoans() else onOpenPersons() }
                                            .padding(vertical = 4.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(Modifier.weight(1f)) {
                                            Text(summary.person.name, style = MaterialTheme.typography.titleSmall)
                                            Text(summary.loanSummaryText, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                        StatusBadge(
                                            text = if (!summary.person.isActive) "Inativo" else if (summary.activeLoans > 0) "Em aberto" else "Cliente",
                                            tone = if (!summary.person.isActive) BadgeTone.DANGER else if (summary.activeLoans > 0) BadgeTone.POSITIVE else BadgeTone.NEUTRAL
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Card de posição financeira principal
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
                ) {
                    Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "Principal em aberto",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            StatusBadge(
                                text = "${state.activeLoansCount} ativo(s)",
                                tone = if (state.activeLoansCount > 0) BadgeTone.POSITIVE else BadgeTone.NEUTRAL
                            )
                        }
                        MoneyText(
                            cents = report?.principalOpenCents ?: 0L,
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            MetricTile(
                                label = "Juros pendentes",
                                cents = report?.interestPendingCents ?: 0L,
                                modifier = Modifier.weight(1f)
                            )
                            MetricTile(
                                label = "Recebido no mês",
                                cents = report?.totalReceivedCents ?: 0L,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            MetricTile(
                                label = "Previsto no mês",
                                cents = report?.plannedCents ?: 0L,
                                modifier = Modifier.weight(1f)
                            )
                            MetricTile(
                                label = "Vencidos (${report?.overdueCount ?: 0})",
                                cents = report?.overdueCents ?: 0L,
                                danger = (report?.overdueCount ?: 0) > 0,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }

                // Ações rápidas — botão principal + grade 2x2 evitando quebra de texto
                Button(
                    onClick = onAddLoan,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp)
                ) {
                    Icon(Icons.Default.Add, contentDescription = null)
                    Text(" Adicionar crédito", maxLines = 1, softWrap = false)
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    QuickActionButton(
                        label = "Clientes",
                        onClick = onOpenPersons,
                        modifier = Modifier.weight(1f)
                    )
                    QuickActionButton(
                        label = "Empréstimos (${state.totalLoansCount})",
                        onClick = onOpenLoans,
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    QuickActionButton(
                        label = "Calendário",
                        onClick = onOpenCalendar,
                        modifier = Modifier.weight(1f)
                    )
                    QuickActionButton(
                        label = "Relatórios",
                        onClick = onOpenReports,
                        modifier = Modifier.weight(1f)
                    )
                }

                // Próximos vencimentos
                SectionHeader(title = "Próximos vencimentos", subtitle = "Compromissos combinados em aberto")
                if (state.upcomingDues.isEmpty()) {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
                    ) {
                        EmptyContent(
                            title = "Nenhum vencimento em aberto",
                            description = "Cadastre um crédito para acompanhar os recebimentos previstos.",
                            actionLabel = "Adicionar crédito",
                            onAction = onAddLoan
                        )
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        state.upcomingDues.forEach { item ->
                            DuePreviewRow(item = item, today = today)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun QuickActionButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    OutlinedButton(
        onClick = onClick,
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp)
    ) {
        Text(
            text = label,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun MetricTile(
    label: String,
    cents: Long,
    modifier: Modifier = Modifier,
    danger: Boolean = false
) {
    Surface(
        modifier = modifier,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = RoundedCornerShape(14.dp)
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            MoneyText(
                cents = cents,
                style = MaterialTheme.typography.titleMedium,
                color = if (danger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
private fun DuePreviewRow(item: DueItem, today: LocalDate) {
    val status = item.status(today)
    val (statusLabel, tone) = when (status) {
        DueStatus.OVERDUE -> "Vencido" to BadgeTone.DANGER
        DueStatus.TODAY -> "Vence hoje" to BadgeTone.WARNING
        DueStatus.UPCOMING -> "A vencer" to BadgeTone.POSITIVE
    }
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(item.personName, style = MaterialTheme.typography.titleSmall)
                Text(
                    "${InputParser.formatDate(item.dueDate)} • ${item.mode.label}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                MoneyText(item.amountCents, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                StatusBadge(text = statusLabel, tone = tone)
            }
        }
    }
}

@Preview(name = "Dashboard Escuro", showBackground = true)
@Composable
private fun DashboardDarkPreview() {
    val sample = DashboardUiState(
        isLoading = false,
        report = GeneralReport(
            period = ReportPeriod(LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 30)),
            totalLoanedCents = 250_000,
            principalReceivedCents = 50_000,
            interestReceivedCents = 25_000,
            totalReceivedCents = 75_000,
            plannedCents = 42_000,
            plannedCount = 2,
            loanCountInPeriod = 2,
            principalOpenCents = 200_000,
            interestPendingCents = 22_000,
            overdueCents = 10_000,
            overdueCount = 1,
            activeLoanCount = 2,
            totalLoanCount = 3,
            monthly = emptyList()
        ),
        upcomingDues = listOf(
            DueItem(1, 1, 1, "Ana Souza", ReceiptMode.INTEREST_AND_PRINCIPAL, 2_000, 20_000, LocalDate.of(2026, 12, 10))
        ),
        activePersonsCount = 4,
        totalPersonsCount = 5,
        activeLoansCount = 2,
        totalLoansCount = 3,
        themeMode = ThemeMode.DARK
    )
    ControleCreditoTheme(ThemeMode.DARK) {
        DashboardContent(
            state = sample,
            contentPadding = PaddingValues(0.dp),
            onSearchQueryChange = {}, onCycleTheme = {}, onRetry = {}, onAddLoan = {}, onOpenPersons = {},
            onOpenLoans = {}, onOpenCalendar = {}, onOpenReports = {}
        )
    }
}
