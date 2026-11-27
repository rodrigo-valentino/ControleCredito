package com.controlecredito.feature.loans

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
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
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            LoanListFilter.entries.forEach { f ->
                                FilterChip(
                                    selected = state.filter == f,
                                    onClick = { viewModel.setFilter(f) },
                                    label = { Text(f.label) }
                                )
                            }
                        }
                    }

                    val visible = state.visibleLoans
                    if (visible.isEmpty()) {
                        EmptyContent(
                            title = if (state.allLoans.isEmpty()) "Nenhum empréstimo cadastrado" else "Nenhum empréstimo neste filtro",
                            description = if (state.allLoans.isEmpty()) {
                                "Adicione um crédito para acompanhar vencimentos, juros e amortizações."
                            } else {
                                "Altere o filtro acima para visualizar outros empréstimos."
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
                                LoanSummaryCard(loan = loan, onClick = { viewModel.selectLoan(loan.id) })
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
