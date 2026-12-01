package com.controlecredito.domain.model

/** Visão de lista: valores já calculados a partir dos registros independentes. */
data class LoanSummary(
    val id: Long,
    val personId: Long,
    val personName: String,
    val originalPrincipalCents: Long,
    val principalPaidCents: Long,
    val pendingInterestCents: Long,
    val interestReceivedCents: Long,
    val dueDate: String,
    val status: String,
    val receiptMode: ReceiptMode = ReceiptMode.INTEREST_ONLY,
    /** Pendente do compromisso em aberto (o que está combinado receber no próximo vencimento). */
    val nextInterestCents: Long = 0,
    val nextPrincipalCents: Long = 0
) {
    /** Informativo: o principal em aberto NÃO é somado ao valor previsto de recebimento. */
    val principalRemainingCents: Long get() = (originalPrincipalCents - principalPaidCents).coerceAtLeast(0)
    val nextReceiptCents: Long get() = nextInterestCents + nextPrincipalCents
    /** Saldo total necessário para quitar a dívida hoje (principal restante + juros pendentes). */
    val totalDebtCents: Long get() = principalRemainingCents + pendingInterestCents.coerceAtLeast(0)
}
