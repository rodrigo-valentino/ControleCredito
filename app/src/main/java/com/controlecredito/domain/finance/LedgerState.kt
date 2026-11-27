package com.controlecredito.domain.finance

import com.controlecredito.domain.model.InterestChargeModel
import com.controlecredito.domain.model.NewLoan
import com.controlecredito.domain.model.ReceiptMode
import com.controlecredito.domain.model.ReceiptTerms
import java.time.LocalDate

data class LoanState(
    val id: Long,
    val personId: Long,
    val originalPrincipalCents: Long,
    val terms: InterestTerms,
    val startDate: LocalDate,
    val dueDate: LocalDate,
    val status: String,
    val chargeModel: InterestChargeModel = InterestChargeModel.PER_PERIOD,
    val installmentCount: Int? = null
)

/**
 * Um período de juros + o compromisso de recebimento ligado a ele.
 * expectedCents/paidCents referem-se aos JUROS combinados/recebidos; o principal combinado
 * para o vencimento fica em expectedPrincipalCents/paidPrincipalCents.
 */
data class PeriodState(
    val id: Long,
    val dueDate: LocalDate,
    val expectedCents: Long,
    val paidCents: Long,
    val status: String,
    val principalBaseCents: Long = 0,
    val mode: ReceiptMode = ReceiptMode.INTEREST_ONLY,
    val calculatedInterestCents: Long = expectedCents,
    val agreedPrincipalCents: Long = 0,
    val expectedPrincipalCents: Long = 0,
    val paidPrincipalCents: Long = 0
) {
    val pendingInterestCents: Long get() = (expectedCents - paidCents).coerceAtLeast(0)
    val pendingPrincipalCents: Long get() = (expectedPrincipalCents - paidPrincipalCents).coerceAtLeast(0)
    val pendingCents: Long get() = pendingInterestCents + pendingPrincipalCents
}

data class AgreementState(val id: Long, val terms: ReceiptTerms, val anchorDueDate: LocalDate, val anchorIndex: Int)

data class AllocationState(val type: String, val periodId: Long?, val amountCents: Long)

data class ReceivedPayment(val id: Long, val allocations: List<AllocationState>)

data class AllocationDraft(val type: String, val periodId: Long?, val amountCents: Long)

data class CommitmentDraft(
    val agreementId: Long,
    val mode: ReceiptMode,
    val calculatedInterestCents: Long,
    val agreedPrincipalCents: Long,
    val expectedPrincipalCents: Long
)

data class PeriodUpdate(
    val paidInterestCents: Long,
    val paidPrincipalCents: Long,
    val expectedInterestCents: Long,
    val expectedPrincipalCents: Long,
    val status: String
)

/** Acesso aos dados do livro-caixa. Implementado com Room (app) e em memória (testes). */
interface LedgerStore {
    suspend fun <T> inTransaction(block: suspend () -> T): T

    suspend fun isPersonActive(personId: Long): Boolean = true

    suspend fun createLoan(loan: NewLoan, atMillis: Long): Long
    suspend fun loan(loanId: Long): LoanState?
    suspend fun updateLoan(loanId: Long, dueDate: LocalDate, status: String)
    suspend fun updateLoanTerms(loanId: Long, terms: InterestTerms)

    /** Períodos (com compromisso) em ordem de criação, inclusive cancelados. */
    suspend fun periods(loanId: Long): List<PeriodState>
    suspend fun addPeriod(loanId: Long, draft: PeriodDraft, commitment: CommitmentDraft, status: String): Long
    suspend fun updatePeriod(periodId: Long, update: PeriodUpdate)
    suspend fun updateCommitment(periodId: Long, agreementId: Long, mode: ReceiptMode, calculatedInterestCents: Long, agreedPrincipalCents: Long)
    suspend fun setPeriodDueDate(periodId: Long, dueDate: LocalDate)
    suspend fun cancelPeriod(periodId: Long)

    suspend fun currentAgreement(loanId: Long): AgreementState?
    suspend fun addAgreement(loanId: Long, terms: ReceiptTerms, anchorDueDate: LocalDate, anchorIndex: Int, atMillis: Long): Long
    suspend fun supersedeAgreement(agreementId: Long, atMillis: Long)
    suspend fun addRenegotiation(
        loanId: Long, previousDue: LocalDate, newDue: LocalDate,
        previousTerms: InterestTerms, newTerms: InterestTerms, reason: String?, atMillis: Long
    ): Long

    /** Soma das alocações de principal de pagamentos RECEIVED. */
    suspend fun principalPaid(loanId: Long): Long
    suspend fun lastReceivedPayment(loanId: Long): ReceivedPayment?
    suspend fun addPayment(loanId: Long, totalCents: Long, dateMillis: Long, notes: String?, allocations: List<AllocationDraft>): Long
    suspend fun markPaymentReversed(paymentId: Long)

    suspend fun audit(
        loanId: Long, personId: Long, entityType: String, entityId: Long, operation: String,
        oldValue: String?, newValue: String?, atMillis: Long
    )
}
