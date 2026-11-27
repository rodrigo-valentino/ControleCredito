package com.controlecredito.domain.finance

import com.controlecredito.domain.model.ReceiptMode
import com.controlecredito.domain.model.ReceiptTerms

data class CommitmentAmounts(val interestCents: Long, val principalCents: Long) {
    val totalCents: Long get() = interestCents + principalCents
}

/** Define QUANTO está combinado receber em cada vencimento, conforme a modalidade do acordo. */
object CommitmentPlanner {

    fun amounts(terms: ReceiptTerms, calculatedInterestCents: Long, principalRemainingCents: Long): CommitmentAmounts {
        val rem = principalRemainingCents.coerceAtLeast(0)
        val installment = terms.principalInstallmentCents ?: 0
        return when (terms.mode) {
            ReceiptMode.INTEREST_ONLY -> CommitmentAmounts(calculatedInterestCents, 0)
            ReceiptMode.PRINCIPAL_ONLY -> CommitmentAmounts(0, minOf(installment, rem))
            ReceiptMode.INTEREST_AND_PRINCIPAL -> CommitmentAmounts(calculatedInterestCents, minOf(installment, rem))
            ReceiptMode.FREE -> {
                // valor total combinado: primeiro cobre os juros do período, o excedente é principal
                val total = terms.freeAmountCents ?: 0
                val interest = minOf(total, calculatedInterestCents)
                CommitmentAmounts(interest, minOf(total - interest, rem))
            }
        }
    }

    /** O principal esperado nunca passa do que ainda existe de dívida: min(combinado, já recebido + saldo). */
    fun effectiveExpectedPrincipal(agreedCents: Long, paidCents: Long, principalRemainingCents: Long): Long =
        minOf(agreedCents, paidCents + principalRemainingCents.coerceAtLeast(0))
}
