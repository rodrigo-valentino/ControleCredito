package com.controlecredito.feature.loans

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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.controlecredito.ui.components.ConfirmDialog
import com.controlecredito.ui.components.EmptyContent
import com.controlecredito.ui.components.ErrorContent
import com.controlecredito.ui.components.LoadingContent
import com.controlecredito.ui.components.LoanSummaryCard

@Composable
fun LoansScreen(
    contentPadding: PaddingValues,
    onAddLoan: () -> Unit,
    viewModel: LoansViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    Box(Modifier.fillMaxSize().padding(contentPadding)) {
        when {
            state.isLoading -> LoadingContent(message = "Carregando empréstimos...")
            state.errorMessage != null -> ErrorContent(state.errorMessage!!, onRetry = viewModel::retry)
            else -> {
                Column(Modifier.fillMaxSize()) {
                    Column(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text("Empréstimos", style = MaterialTheme.typography.headlineSmall)
                        OutlinedTextField(
                            value = state.searchQuery,
                            onValueChange = viewModel::onSearchQueryChange,
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            placeholder = { Text("Buscar por cliente ou apelido") },
                            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                            trailingIcon = {
                                if (state.searchQuery.isNotEmpty()) {
                                    IconButton(onClick = { viewModel.onSearchQueryChange("") }) {
                                        Icon(Icons.Default.Close, contentDescription = "Limpar busca")
                                    }
                                }
                            }
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            LoanListFilter.entries.forEach { f ->
                                FilterChip(
                                    selected = state.filter == f,
                                    onClick = { viewModel.setFilter(f) },
                                    label = { Text(f.label) }
                                )
                            }
                        }

                        state.feedbackMessage?.let { msg ->
                            Surface(
                                color = MaterialTheme.colorScheme.primaryContainer,
                                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(msg, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                                    TextButton(onClick = viewModel::clearFeedback) { Text("OK") }
                                }
                            }
                        }

                        state.actionErrorMessage?.let { err ->
                            Surface(
                                color = MaterialTheme.colorScheme.errorContainer,
                                contentColor = MaterialTheme.colorScheme.onErrorContainer,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(err, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                                    TextButton(onClick = viewModel::clearFeedback) { Text("Fechar") }
                                }
                            }
                        }
                    }

                    val visible = state.visibleLoans
                    if (visible.isEmpty()) {
                        EmptyContent(
                            title = if (state.allLoans.isEmpty()) "Nenhum empréstimo cadastrado" else "Nenhum empréstimo encontrado",
                            description = if (state.allLoans.isEmpty()) {
                                "Adicione um crédito para acompanhar vencimentos, juros e amortizações."
                            } else {
                                "Ajuste a busca ou o filtro acima para visualizar outros empréstimos."
                            },
                            actionLabel = if (state.allLoans.isEmpty()) "Adicionar crédito" else null,
                            onAction = if (state.allLoans.isEmpty()) onAddLoan else null
                        )
                    } else {
                        LazyColumn(
                            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 88.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            items(visible, key = { it.id }) { loan ->
                                LoanSummaryCard(
                                    loan = loan,
                                    onClick = { viewModel.selectLoan(loan.id) },
                                    onReceiveInstallment = { viewModel.requestReceiveInstallment(loan) },
                                    onPayInterestOnly = { viewModel.requestPayInterestOnly(loan) },
                                    onPayoffDebt = { viewModel.requestPayoffDebt(loan) }
                                )
                            }
                        }
                    }
                }
            }
        }

        FloatingActionButton(
            onClick = onAddLoan,
            modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp)
        ) { Icon(Icons.Default.Add, contentDescription = "Adicionar crédito") }
    }

    state.pendingQuickPayment?.let { prompt ->
        ConfirmDialog(
            title = prompt.kind.title,
            message = prompt.detail,
            confirmLabel = "Confirmar recebimento",
            onConfirm = viewModel::confirmQuickPayment,
            onDismiss = viewModel::dismissQuickPayment
        )
    }

    state.allLoans.firstOrNull { it.id == state.selectedLoanId }?.let { loan ->
        val payments by remember(loan.id) { viewModel.payments(loan.id) }
            .collectAsStateWithLifecycle(initialValue = emptyList())
        val dueSchedule by remember(loan.id) { viewModel.dueSchedule(loan.id) }
            .collectAsStateWithLifecycle(initialValue = emptyList())
        LoanDetailDialog(
            loan = loan,
            payments = payments,
            dueSchedule = dueSchedule,
            onPayInterest = { text, cb -> viewModel.payInterest(loan.id, text, cb) },
            onPayPrincipal = { text, cb -> viewModel.payPrincipal(loan.id, text, cb) },
            onReceive = { text, cb -> viewModel.receive(loan.id, text, cb) },
            onRenegotiate = { form, cb -> viewModel.renegotiate(loan.id, form, cb) },
            onReverseLast = { cb -> viewModel.reverseLastPayment(loan.id, cb) },
            onDismiss = { viewModel.selectLoan(null) }
        )
    }
}
