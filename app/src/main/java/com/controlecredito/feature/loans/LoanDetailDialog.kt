package com.controlecredito.feature.loans

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.controlecredito.core.common.InputParser
import com.controlecredito.core.common.formatBrl
import com.controlecredito.domain.model.LoanDueItem
import com.controlecredito.domain.model.LoanStatus
import com.controlecredito.domain.model.LoanSummary
import com.controlecredito.domain.model.PaymentRecord
import com.controlecredito.domain.model.PeriodStatus
import com.controlecredito.domain.model.ReceiptMode
import com.controlecredito.ui.components.BadgeTone
import com.controlecredito.ui.components.ConfirmDialog
import com.controlecredito.ui.components.DatePickerField
import com.controlecredito.ui.components.MoneyText
import com.controlecredito.ui.components.MoneyTextField
import com.controlecredito.ui.components.StatusBadge

@Composable
fun LoanDetailDialog(
    loan: LoanSummary,
    payments: List<PaymentRecord>,
    dueSchedule: List<LoanDueItem>,
    onPayInterest: (String, (String?) -> Unit) -> Unit,
    onPayPrincipal: (String, (String?) -> Unit) -> Unit,
    onReceive: (String, (String?) -> Unit) -> Unit,
    onRenegotiate: (RenegotiationForm, (String?) -> Unit) -> Unit,
    onReverseLast: ((String?) -> Unit) -> Unit,
    onDismiss: () -> Unit
) {
    var amount by rememberSaveable { mutableStateOf("") }
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    var feedback by rememberSaveable { mutableStateOf<String?>(null) }
    var confirmReverse by rememberSaveable { mutableStateOf(false) }
    var showRenegotiate by rememberSaveable { mutableStateOf(false) }
    val result: (String?) -> Unit = { msg ->
        error = msg
        if (msg == null) {
            amount = ""
            feedback = "Operação registrada com sucesso."
        } else {
            feedback = null
        }
    }
    val paid = loan.status == LoanStatus.PAID

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(loan.personName, modifier = Modifier.weight(1f))
                StatusBadge(
                    text = if (paid) "Quitado" else "Ativo",
                    tone = if (paid) BadgeTone.POSITIVE else BadgeTone.NEUTRAL
                )
            }
        },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Acordo: ${loan.receiptMode.label}", style = MaterialTheme.typography.titleSmall)
                if (paid) {
                    Text("Empréstimo quitado integralmente.", color = MaterialTheme.colorScheme.primary)
                } else if (loan.nextReceiptCents > 0) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text("Próximo recebimento (${InputParser.formatIso(loan.dueDate)})", style = MaterialTheme.typography.labelMedium)
                            MoneyText(
                                cents = loan.nextReceiptCents,
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Bold
                            )
                            if (loan.nextInterestCents > 0 && loan.nextPrincipalCents > 0) {
                                Text(
                                    "Juros ${loan.nextInterestCents.formatBrl()} + principal ${loan.nextPrincipalCents.formatBrl()}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                } else {
                    Text("Nenhum recebimento previsto no momento.")
                }

                HorizontalDivider()
                Text("Resumo financeiro", style = MaterialTheme.typography.labelLarge)
                DetailMoneyRow("Valor original", loan.originalPrincipalCents)
                DetailMoneyRow("Principal em aberto", loan.principalRemainingCents)
                DetailMoneyRow("Juros pendentes", loan.pendingInterestCents)
                DetailMoneyRow("Juros recebidos", loan.interestReceivedCents)

                if (!paid) {
                    HorizontalDivider()
                    MoneyTextField(
                        value = amount,
                        onValueChange = { amount = it; error = null; feedback = null },
                        label = "Valor recebido",
                        errorText = error
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        if (loan.receiptMode != ReceiptMode.INTEREST_ONLY && loan.nextReceiptCents > 0) {
                            Button(onClick = { onReceive(amount, result) }, modifier = Modifier.weight(1f)) { Text("Receber") }
                        } else {
                            Button(onClick = { onPayInterest(amount, result) }, modifier = Modifier.weight(1f)) { Text("Pagar juros") }
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        if (loan.receiptMode != ReceiptMode.INTEREST_ONLY && loan.nextReceiptCents > 0) {
                            OutlinedButton(onClick = { onPayInterest(amount, result) }, modifier = Modifier.weight(1f)) { Text("Só juros") }
                        }
                        OutlinedButton(onClick = { onPayPrincipal(amount, result) }, modifier = Modifier.weight(1f)) { Text("Amortizar") }
                    }
                    TextButton(onClick = { showRenegotiate = true }) { Text("Renegociar condições") }
                }
                feedback?.let { Text(it, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall) }

                HorizontalDivider()
                Text("Vencimentos", style = MaterialTheme.typography.titleSmall)
                if (dueSchedule.isEmpty()) {
                    Text("Nenhum vencimento registrado.", style = MaterialTheme.typography.bodySmall)
                } else {
                    dueSchedule.forEach { due ->
                        val (label, tone) = when (due.status) {
                            PeriodStatus.PAID -> "Quitado" to BadgeTone.POSITIVE
                            PeriodStatus.PARTIAL -> "Parcial" to BadgeTone.WARNING
                            else -> "Pendente" to BadgeTone.NEUTRAL
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(InputParser.formatDate(due.dueDate), style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
                                Text(
                                    "Previsto ${due.totalExpectedCents.formatBrl()} • Pago ${due.totalPaidCents.formatBrl()}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            StatusBadge(text = label, tone = tone)
                        }
                    }
                }

                HorizontalDivider()
                Text("Histórico de pagamentos", style = MaterialTheme.typography.titleSmall)
                if (payments.isEmpty()) Text("Nenhum pagamento registrado.", style = MaterialTheme.typography.bodySmall)
                payments.forEach { p ->
                    val parts = listOfNotNull(
                        p.interestCents.takeIf { it > 0 }?.let { "Juros ${it.formatBrl()}" },
                        p.principalCents.takeIf { it > 0 }?.let { "Principal ${it.formatBrl()}" }
                    ).joinToString(" • ")
                    Text(
                        "${InputParser.formatMillis(p.dateMillis)} — $parts" + if (p.isReversed) " (estornado)" else "",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (p.isReversed) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface
                    )
                }
                if (payments.any { !it.isReversed }) {
                    TextButton(onClick = { confirmReverse = true }) {
                        Text("Estornar último pagamento", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Fechar") } }
    )

    if (confirmReverse) {
        ConfirmDialog(
            title = "Estornar pagamento?",
            message = "O último pagamento recebido será marcado como estornado e os saldos serão recalculados. O registro permanece no histórico.",
            confirmLabel = "Estornar",
            isDestructive = true,
            onConfirm = { confirmReverse = false; onReverseLast(result) },
            onDismiss = { confirmReverse = false }
        )
    }

    if (showRenegotiate) {
        RenegotiationDialog(
            current = loan.receiptMode,
            onDismiss = { showRenegotiate = false },
            onConfirm = { form, onError ->
                onRenegotiate(form) { msg ->
                    if (msg == null) {
                        showRenegotiate = false
                        feedback = "Renegociação registrada com sucesso."
                    } else onError(msg)
                }
            }
        )
    }
}

@Composable
private fun DetailMoneyRow(label: String, cents: Long) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        MoneyText(cents, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun RenegotiationDialog(
    current: ReceiptMode,
    onDismiss: () -> Unit,
    onConfirm: (RenegotiationForm, (String) -> Unit) -> Unit
) {
    var modeName by rememberSaveable { mutableStateOf(current.name) }
    var installment by rememberSaveable { mutableStateOf("") }
    var freeAmount by rememberSaveable { mutableStateOf("") }
    var newDue by rememberSaveable { mutableStateOf("") }
    var reason by rememberSaveable { mutableStateOf("") }
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    val mode = ReceiptMode.valueOf(modeName)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Renegociar") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "O histórico anterior é mantido; o compromisso em aberto e os próximos seguem o novo acordo.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                ReceiptMode.entries.forEach { m ->
                    FilterChip(mode == m, { modeName = m.name }, label = { Text(m.label) })
                }
                if (mode == ReceiptMode.PRINCIPAL_ONLY || mode == ReceiptMode.INTEREST_AND_PRINCIPAL) {
                    MoneyTextField(installment, { installment = it }, label = "Principal por vencimento")
                }
                if (mode == ReceiptMode.FREE) {
                    MoneyTextField(freeAmount, { freeAmount = it }, label = "Valor combinado por vencimento")
                }
                DatePickerField(newDue, { newDue = it }, label = "Novo vencimento (opcional)")
                OutlinedTextField(reason, { reason = it }, label = { Text("Motivo (opcional)") }, shape = RoundedCornerShape(14.dp))
                error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                error = null
                onConfirm(RenegotiationForm(mode, installment, freeAmount, newDue, reason)) { msg -> error = msg }
            }) { Text("Confirmar") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } }
    )
}
