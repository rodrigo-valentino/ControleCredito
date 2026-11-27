package com.controlecredito.domain.finance

import com.controlecredito.domain.calendar.DueItem
import com.controlecredito.domain.model.AllocationType
import com.controlecredito.domain.model.LoanStatus
import com.controlecredito.domain.model.NewLoan
import com.controlecredito.domain.model.PaymentStatus
import com.controlecredito.domain.model.PeriodStatus
import com.controlecredito.domain.model.ReceiptMode
import com.controlecredito.domain.model.ReceiptTerms
import java.time.LocalDate
import kotlin.coroutines.Continuation
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.coroutines.startCoroutine

/** Executa uma suspend fun que nunca suspende de verdade (store em memória), sem kotlinx. */
fun <T> runSuspend(block: suspend () -> T): T {
    var result: Result<T>? = null
    block.startCoroutine(Continuation(EmptyCoroutineContext) { result = it })
    return result!!.getOrThrow()
}

/** Banco em memória com rollback de transação, espelhando o comportamento do Room. */
class FakeLedgerStore : LedgerStore {
    data class P(val id: Long, val loanId: Long, var status: String, val allocs: List<AllocationDraft>)
    data class Per(
        val id: Long, val loanId: Long, var dueDate: LocalDate, var expected: Long, var paid: Long, var status: String,
        val principalBase: Long = 0, var mode: ReceiptMode = ReceiptMode.INTEREST_ONLY, var calc: Long = 0,
        var agreedPrin: Long = 0, var expectedPrin: Long = 0, var paidPrin: Long = 0, var agreementId: Long = 0
    )
    data class Agr(val id: Long, val loanId: Long, val terms: ReceiptTerms, val anchorDue: LocalDate, val anchorIndex: Int, var supersededAt: Long?)
    data class Reneg(val id: Long, val loanId: Long, val prevDue: LocalDate, val newDue: LocalDate, val prevTerms: InterestTerms, val newTerms: InterestTerms, val reason: String?)
    data class A(val op: String, val entityType: String, val old: String?, val new: String?)

    var loan: LoanState? = null
    val periods = mutableListOf<Per>()
    val payments = mutableListOf<P>()
    val agreements = mutableListOf<Agr>()
    val renegotiations = mutableListOf<Reneg>()
    val auditLog = mutableListOf<A>()
    val inactivePersons = mutableSetOf<Long>()
    val audits: List<String> get() = auditLog.map { it.op }
    private var seq = 0L

    /** Cria o empréstimo pelo mesmo caminho do app ([LoanCreator]); a auditoria de criação é descartada. */
    fun seed(
        original: Long, terms: InterestTerms, start: LocalDate, firstDue: LocalDate,
        receipt: ReceiptTerms = ReceiptTerms()
    ) {
        runSuspend { LoanCreator(this) { 1L }.create(NewLoan(1, original, terms, start, firstDue, null, receipt)) }
        auditLog.clear()
    }

    /** Equivalente à consulta SQL da agenda: pendente combinado de cada compromisso em aberto. */
    fun dueItems(name: String = "Ana"): List<DueItem> = periods
        .filter { it.status != PeriodStatus.PAID && it.status != PeriodStatus.CANCELED }
        .map { DueItem(it.loanId, it.id, 1, name, it.mode, (it.expected - it.paid).coerceAtLeast(0), (it.expectedPrin - it.paidPrin).coerceAtLeast(0), it.dueDate) }
        .filter { it.amountCents > 0 }

    fun principalRemaining(): Long = loan!!.originalPrincipalCents - runSuspend { principalPaid(1) }

    override suspend fun <T> inTransaction(block: suspend () -> T): T {
        val l = loan; val ps = periods.map { it.copy() }; val pm = payments.map { it.copy() }; val au = auditLog.toList()
        val ag = agreements.map { it.copy() }; val rn = renegotiations.toList(); val inact = inactivePersons.toSet(); val s = seq
        try { return block() } catch (e: Throwable) {
            loan = l; periods.clear(); periods += ps; payments.clear(); payments += pm; auditLog.clear(); auditLog += au
            agreements.clear(); agreements += ag; renegotiations.clear(); renegotiations += rn
            inactivePersons.clear(); inactivePersons += inact; seq = s
            throw e
        }
    }

    override suspend fun isPersonActive(personId: Long): Boolean = personId !in inactivePersons

    override suspend fun createLoan(loan: NewLoan, atMillis: Long): Long {
        this.loan = LoanState(
            1, loan.personId, loan.principalCents, loan.terms, loan.startDate, loan.firstDueDate,
            LoanStatus.ACTIVE, loan.chargeModel, loan.installmentCount
        )
        return 1
    }
    override suspend fun loan(loanId: Long) = loan
    override suspend fun updateLoan(loanId: Long, dueDate: LocalDate, status: String) { loan = loan!!.copy(dueDate = dueDate, status = status) }
    override suspend fun updateLoanTerms(loanId: Long, terms: InterestTerms) { loan = loan!!.copy(terms = terms) }

    override suspend fun periods(loanId: Long) = periods.map {
        PeriodState(it.id, it.dueDate, it.expected, it.paid, it.status, it.principalBase, it.mode, it.calc, it.agreedPrin, it.expectedPrin, it.paidPrin)
    }
    override suspend fun addPeriod(loanId: Long, draft: PeriodDraft, commitment: CommitmentDraft, status: String): Long {
        periods += Per(++seq, loanId, draft.dueDate, draft.interestExpectedCents, 0, status, draft.principalBaseCents, commitment.mode,
            commitment.calculatedInterestCents, commitment.agreedPrincipalCents, commitment.expectedPrincipalCents, 0, commitment.agreementId)
        return seq
    }
    override suspend fun updatePeriod(periodId: Long, update: PeriodUpdate) {
        periods.first { it.id == periodId }.let {
            it.paid = update.paidInterestCents; it.paidPrin = update.paidPrincipalCents
            it.expected = update.expectedInterestCents; it.expectedPrin = update.expectedPrincipalCents; it.status = update.status
        }
    }
    override suspend fun updateCommitment(periodId: Long, agreementId: Long, mode: ReceiptMode, calculatedInterestCents: Long, agreedPrincipalCents: Long) {
        periods.first { it.id == periodId }.let { it.agreementId = agreementId; it.mode = mode; it.calc = calculatedInterestCents; it.agreedPrin = agreedPrincipalCents }
    }
    override suspend fun setPeriodDueDate(periodId: Long, dueDate: LocalDate) { periods.first { it.id == periodId }.dueDate = dueDate }
    override suspend fun cancelPeriod(periodId: Long) { periods.first { it.id == periodId }.status = PeriodStatus.CANCELED }

    override suspend fun currentAgreement(loanId: Long) =
        agreements.lastOrNull { it.supersededAt == null }?.let { AgreementState(it.id, it.terms, it.anchorDue, it.anchorIndex) }
    override suspend fun addAgreement(loanId: Long, terms: ReceiptTerms, anchorDueDate: LocalDate, anchorIndex: Int, atMillis: Long): Long {
        agreements += Agr(++seq, loanId, terms, anchorDueDate, anchorIndex, null); return seq
    }
    override suspend fun supersedeAgreement(agreementId: Long, atMillis: Long) { agreements.first { it.id == agreementId }.supersededAt = atMillis }
    override suspend fun addRenegotiation(loanId: Long, previousDue: LocalDate, newDue: LocalDate, previousTerms: InterestTerms, newTerms: InterestTerms, reason: String?, atMillis: Long): Long {
        renegotiations += Reneg(++seq, loanId, previousDue, newDue, previousTerms, newTerms, reason); return seq
    }

    override suspend fun principalPaid(loanId: Long) = payments.filter { it.status == PaymentStatus.RECEIVED }
        .flatMap { it.allocs }.filter { it.type == AllocationType.PRINCIPAL }.sumOf { it.amountCents }
    override suspend fun lastReceivedPayment(loanId: Long) = payments.lastOrNull { it.status == PaymentStatus.RECEIVED }
        ?.let { p -> ReceivedPayment(p.id, p.allocs.map { AllocationState(it.type, it.periodId, it.amountCents) }) }
    override suspend fun addPayment(loanId: Long, totalCents: Long, dateMillis: Long, notes: String?, allocations: List<AllocationDraft>): Long {
        check(allocations.sumOf { it.amountCents } == totalCents) // integridade: soma das alocações = pagamento
        payments += P(++seq, loanId, PaymentStatus.RECEIVED, allocations); return seq
    }
    override suspend fun markPaymentReversed(paymentId: Long) { payments.first { it.id == paymentId }.status = PaymentStatus.REVERSED }

    override suspend fun audit(
        loanId: Long, personId: Long, entityType: String, entityId: Long, operation: String,
        oldValue: String?, newValue: String?, atMillis: Long
    ) { auditLog += A(operation, entityType, oldValue, newValue) }
}
