package com.controlecredito.domain.finance

import com.controlecredito.domain.finance.AuditJson.obj
import com.controlecredito.domain.model.AllocationType
import com.controlecredito.domain.model.LoanStatus
import com.controlecredito.domain.model.PeriodStatus
import com.controlecredito.domain.model.ReceiptTerms
import java.time.LocalDate
import javax.inject.Inject

/**
 * Pagamentos, estornos e renegociações. Tudo roda numa transação, grava auditoria com
 * oldValue/newValue e levanta [PaymentRejectedException] quando viola uma regra de negócio.
 *
 * O "compromisso" é o que está combinado receber num vencimento (juros e/ou principal,
 * conforme o acordo). Pagamentos reduzem somente o saldo pendente desse compromisso.
 */
class PaymentProcessor(
    private val store: LedgerStore,
    private val now: () -> Long
) {
    @Inject constructor(store: LedgerStore) : this(store, { System.currentTimeMillis() })

    private enum class PayKind(val operation: String) {
        INTEREST("PAYMENT_INTEREST"), PRINCIPAL("PAYMENT_PRINCIPAL"), COMMITMENT("PAYMENT_COMMITMENT")
    }

    /** Paga juros do compromisso em aberto. Nunca reduz o principal. */
    suspend fun payInterest(loanId: Long, amountCents: Long, notes: String? = null): Long =
        pay(loanId, amountCents, notes, PayKind.INTEREST)

    /** Paga principal: reduz o saldo e abate o principal combinado do compromisso em aberto. */
    suspend fun payPrincipal(loanId: Long, amountCents: Long, notes: String? = null): Long =
        pay(loanId, amountCents, notes, PayKind.PRINCIPAL)

    /** Recebe o compromisso em aberto: juros primeiro, depois o principal combinado. */
    suspend fun receive(loanId: Long, amountCents: Long, notes: String? = null): Long =
        pay(loanId, amountCents, notes, PayKind.COMMITMENT)

    /**
     * Quita integralmente o empréstimo numa única transação atômica: liquida todos os juros pendentes
     * dos períodos em aberto e o saldo restante do principal. Totalmente auditado e reversível via
     * [reverseLastPayment].
     */
    suspend fun payoff(loanId: Long, notes: String? = null): Long =
        store.inTransaction {
            val loan = requireLoan(loanId)
            if (loan.status == LoanStatus.PAID) throw PaymentRejectedException("Empréstimo já quitado.")
            val periods = activePeriods(loanId)
            val openPeriods = periods.filter { it.status != PeriodStatus.PAID }
            val remaining = (loan.originalPrincipalCents - store.principalPaid(loanId)).coerceAtLeast(0)
            val pendingInterest = openPeriods.sumOf { it.pendingInterestCents }
            val totalPayoff = remaining + pendingInterest
            if (totalPayoff <= 0) throw PaymentRejectedException("Não há saldo pendente para quitação.")

            val open = openPeriods.firstOrNull()
            val principalCreditedToOpen = if (open == null) 0L else minOf(remaining, pendingPrincipal(open, remaining))
            val principalExcess = remaining - principalCreditedToOpen

            val allocations = buildList {
                openPeriods.forEach { p ->
                    if (p.pendingInterestCents > 0) {
                        add(AllocationDraft(AllocationType.INTEREST, p.id, p.pendingInterestCents))
                    }
                }
                if (principalCreditedToOpen > 0) {
                    add(AllocationDraft(AllocationType.PRINCIPAL, open!!.id, principalCreditedToOpen))
                }
                if (principalExcess > 0) {
                    add(AllocationDraft(AllocationType.PRINCIPAL, null, principalExcess))
                }
            }
            check(allocations.sumOf { it.amountCents } == totalPayoff) { "Soma das alocações difere do pagamento." }

            val at = now()
            val paymentId = store.addPayment(loanId, totalPayoff, at, notes ?: "Quitação da dívida", allocations)

            openPeriods.forEach { p ->
                val credited = if (p.id == open?.id) principalCreditedToOpen else 0L
                val paidPrincipal = p.paidPrincipalCents + credited
                val upd = PeriodUpdate(
                    paidInterestCents = p.expectedCents,
                    paidPrincipalCents = paidPrincipal,
                    expectedInterestCents = p.expectedCents,
                    expectedPrincipalCents = paidPrincipal,
                    status = PeriodStatus.PAID
                )
                store.updatePeriod(p.id, upd)
            }
            changeLoan(loan, loan.dueDate, LoanStatus.PAID, at)

            store.audit(
                loanId, loan.personId, "PAYMENT", paymentId, "PAYMENT_PAYOFF",
                obj("principalRemainingCents" to remaining, "interestPendingCents" to pendingInterest, "status" to loan.status),
                obj(
                    "paymentId" to paymentId,
                    "amountCents" to totalPayoff,
                    "interestCents" to pendingInterest,
                    "principalCents" to remaining,
                    "principalRemainingCents" to 0L,
                    "status" to LoanStatus.PAID
                ),
                at
            )
            paymentId
        }

    private suspend fun pay(loanId: Long, amountCents: Long, notes: String?, kind: PayKind): Long =
        store.inTransaction {
            val loan = requireLoan(loanId)
            val periods = activePeriods(loanId)
            val open = periods.firstOrNull { it.status != PeriodStatus.PAID }
            val remaining = loan.originalPrincipalCents - store.principalPaid(loanId)

            val allocations = allocate(kind, amountCents, open, remaining)
            check(allocations.sumOf { it.amountCents } == amountCents) { "Soma das alocações difere do pagamento." }

            val at = now()
            val paymentId = store.addPayment(loanId, amountCents, at, notes, allocations)
            val interestPaid = allocations.filter { it.type == AllocationType.INTEREST }.sumOf { it.amountCents }
            val principalPaid = allocations.filter { it.type == AllocationType.PRINCIPAL }.sumOf { it.amountCents }
            val remainingAfter = remaining - principalPaid

            var loanStatusAfter = loan.status
            var dueAfter = loan.dueDate
            var nextDue: LocalDate? = null
            var updated: PeriodUpdate? = null
            if (open != null) {
                val credited = allocations.filter { it.type == AllocationType.PRINCIPAL && it.periodId == open.id }.sumOf { it.amountCents }
                val upd = recompute(open, open.paidCents + interestPaid, open.paidPrincipalCents + credited, remainingAfter)
                store.updatePeriod(open.id, upd)
                updated = upd
                if (upd.status == PeriodStatus.PAID) {
                    val s = settle(loan, loan.terms, periods, remainingAfter, at)
                    dueAfter = s.due; loanStatusAfter = s.status; nextDue = s.nextDue
                }
            } else if (remainingAfter <= 0) {
                loanStatusAfter = LoanStatus.PAID
            }
            changeLoan(loan, dueAfter, loanStatusAfter, at)

            store.audit(
                loanId, loan.personId, "PAYMENT", paymentId, kind.operation,
                obj(
                    "periodId" to open?.id, "periodPaidCents" to open?.paidCents,
                    "periodPaidPrincipalCents" to open?.paidPrincipalCents, "periodStatus" to open?.status,
                    "principalRemainingCents" to remaining
                ),
                obj(
                    "paymentId" to paymentId, "amountCents" to amountCents,
                    "interestCents" to interestPaid, "principalCents" to principalPaid,
                    "periodId" to open?.id, "periodPaidCents" to updated?.paidInterestCents,
                    "periodPaidPrincipalCents" to updated?.paidPrincipalCents, "periodStatus" to updated?.status,
                    "principalRemainingCents" to remainingAfter, "nextPeriodDueDate" to nextDue
                ),
                at
            )
            paymentId
        }

    private fun allocate(kind: PayKind, amount: Long, open: PeriodState?, remaining: Long): List<AllocationDraft> = when (kind) {
        PayKind.INTEREST -> {
            val o = open ?: throw PaymentRejectedException("Não há juros pendentes neste empréstimo.")
            PaymentAllocator.interestOnly(amount, o.pendingInterestCents)
            listOf(AllocationDraft(AllocationType.INTEREST, o.id, amount))
        }
        PayKind.PRINCIPAL -> {
            PaymentAllocator.principalOnly(amount, remaining)
            val credit = if (open == null) 0L else minOf(amount, pendingPrincipal(open, remaining))
            buildList {
                if (credit > 0) add(AllocationDraft(AllocationType.PRINCIPAL, open!!.id, credit))
                if (amount - credit > 0) add(AllocationDraft(AllocationType.PRINCIPAL, null, amount - credit))
            }
        }
        PayKind.COMMITMENT -> {
            val o = open ?: throw PaymentRejectedException("Não há recebimento previsto em aberto.")
            if (amount <= 0) throw PaymentRejectedException("Valor deve ser positivo")
            val pendingInterest = o.pendingInterestCents
            val pendingPrincipal = pendingPrincipal(o, remaining)
            if (amount > pendingInterest + pendingPrincipal)
                throw PaymentRejectedException("Valor maior que o previsto para este vencimento")
            val interestPart = minOf(amount, pendingInterest)
            buildList {
                if (interestPart > 0) add(AllocationDraft(AllocationType.INTEREST, o.id, interestPart))
                if (amount - interestPart > 0) add(AllocationDraft(AllocationType.PRINCIPAL, o.id, amount - interestPart))
            }
        }
    }

    private fun pendingPrincipal(p: PeriodState, remaining: Long): Long =
        (CommitmentPlanner.effectiveExpectedPrincipal(p.agreedPrincipalCents, p.paidPrincipalCents, remaining) - p.paidPrincipalCents)
            .coerceAtLeast(0)

    private fun recompute(p: PeriodState, paidInterest: Long, paidPrincipal: Long, remaining: Long): PeriodUpdate {
        val expectedPrincipal = CommitmentPlanner.effectiveExpectedPrincipal(p.agreedPrincipalCents, paidPrincipal, remaining)
        return PeriodUpdate(
            paidInterest, paidPrincipal, p.expectedCents, expectedPrincipal,
            LoanLedger.commitmentStatus(p.expectedCents, paidInterest, expectedPrincipal, paidPrincipal)
        )
    }

    private data class Settled(val due: LocalDate, val status: String, val nextDue: LocalDate?)

    /** Compromisso quitado: gera o próximo conforme o acordo vigente, ou encerra o empréstimo. */
    private suspend fun settle(loan: LoanState, terms: InterestTerms, periods: List<PeriodState>, remaining: Long, at: Long): Settled {
        if (remaining <= 0) return Settled(loan.dueDate, LoanStatus.PAID, null)
        val agreement = store.currentAgreement(loan.id) ?: throw IllegalStateException("Acordo do empréstimo não encontrado.")
        val due = createCommitment(loan, terms, agreement, periods, remaining, at)
        return Settled(due, LoanStatus.ACTIVE, due)
    }

    private suspend fun createCommitment(
        loan: LoanState, terms: InterestTerms, agreement: AgreementState,
        periods: List<PeriodState>, remaining: Long, at: Long
    ): LocalDate {
        val index = periods.size
        val due = DueDateCalculator.dueDate(agreement.anchorDueDate, terms, maxOf(0, index - agreement.anchorIndex))
        val calculated = InterestCalculator.expectedForPeriod(
            chargeModel = loan.chargeModel,
            terms = terms,
            originalPrincipalCents = loan.originalPrincipalCents,
            currentPrincipalCents = remaining,
            installmentCount = loan.installmentCount,
            periodIndex = index
        )
        val amounts = CommitmentPlanner.amounts(agreement.terms, calculated, remaining)
        val draft = PeriodDraft(periods.lastOrNull()?.dueDate ?: loan.startDate, due, due, remaining, amounts.interestCents)
        // Compromisso sem valor (ex.: juros 0): nasce quitado e não encadeia novos períodos.
        val status = LoanLedger.commitmentStatus(amounts.interestCents, 0, amounts.principalCents, 0)
        val id = store.addPeriod(
            loan.id, draft,
            CommitmentDraft(agreement.id, agreement.terms.mode, calculated, amounts.principalCents, amounts.principalCents),
            status
        )
        store.audit(
            loan.id, loan.personId, "PERIOD", id, "PERIOD_CREATE", null,
            obj(
                "dueDate" to due, "principalBaseCents" to remaining, "mode" to agreement.terms.mode.name,
                "interestExpectedCents" to amounts.interestCents, "principalExpectedCents" to amounts.principalCents,
                "status" to status
            ),
            at
        )
        return due
    }

    /**
     * Estorna o último pagamento recebido (ordem inversa, para manter os saldos consistentes).
     * Nada é apagado: o pagamento fica REVERSED e compromissos gerados depois ficam CANCELED.
     */
    suspend fun reverseLastPayment(loanId: Long): Long =
        store.inTransaction {
            val loan = requireLoan(loanId)
            val last = store.lastReceivedPayment(loanId)
                ?: throw PaymentRejectedException("Nenhum pagamento para estornar.")
            val at = now()
            store.markPaymentReversed(last.id)
            store.audit(
                loanId, loan.personId, "PAYMENT", last.id, "REVERSAL",
                obj("status" to "RECEIVED", "amountCents" to last.allocations.sumOf { it.amountCents }),
                obj("status" to "REVERSED"), at
            )

            val remainingNow = loan.originalPrincipalCents - store.principalPaid(loanId)
            val before = store.periods(loanId)
            last.allocations.filter { it.periodId != null }.groupBy { it.periodId!! }.forEach { (periodId, allocs) ->
                val p = before.first { it.id == periodId }
                val paidInterest = p.paidCents - allocs.filter { it.type == AllocationType.INTEREST }.sumOf { it.amountCents }
                val paidPrincipal = p.paidPrincipalCents - allocs.filter { it.type == AllocationType.PRINCIPAL }.sumOf { it.amountCents }
                val upd = recompute(p, paidInterest, paidPrincipal, remainingNow)
                store.updatePeriod(periodId, upd)
                store.audit(
                    loanId, loan.personId, "PERIOD", periodId, "PERIOD_UPDATE",
                    obj("paidCents" to p.paidCents, "paidPrincipalCents" to p.paidPrincipalCents, "status" to p.status),
                    obj("paidCents" to upd.paidInterestCents, "paidPrincipalCents" to upd.paidPrincipalCents, "status" to upd.status), at
                )
                before.filter { it.id > periodId && it.status != PeriodStatus.CANCELED }.forEach { later ->
                    check(later.paidCents == 0L && later.paidPrincipalCents == 0L) {
                        "Período posterior com pagamentos; estorne na ordem inversa."
                    }
                    store.cancelPeriod(later.id)
                    store.audit(
                        loanId, loan.personId, "PERIOD", later.id, "PERIOD_CANCEL",
                        obj("status" to later.status), obj("status" to PeriodStatus.CANCELED), at
                    )
                }
            }

            // o saldo de principal mudou: reajusta o teto do principal esperado no compromisso aberto
            val after = activePeriods(loanId)
            val open = after.firstOrNull { it.status != PeriodStatus.PAID }
            if (open != null) {
                val upd = recompute(open, open.paidCents, open.paidPrincipalCents, remainingNow)
                if (upd.expectedPrincipalCents != open.expectedPrincipalCents || upd.status != open.status) store.updatePeriod(open.id, upd)
            }
            changeLoan(loan, open?.dueDate ?: loan.dueDate, LoanLedger.loanStatus(remainingNow, open != null), at)
            last.id
        }

    /**
     * Renegocia: novo acordo (modalidade/valores), novo vencimento e/ou novos juros. O que já foi
     * recebido e todo o histórico anterior são preservados; o compromisso em aberto e os
     * seguintes passam a seguir o novo acordo.
     */
    suspend fun renegotiate(loanId: Long, req: RenegotiationRequest): Long =
        store.inTransaction {
            val loan = requireLoan(loanId)
            req.receipt.validationError()?.let { throw PaymentRejectedException(it) }
            if (loan.status == LoanStatus.PAID) throw PaymentRejectedException("Empréstimo já quitado.")
            val remaining = loan.originalPrincipalCents - store.principalPaid(loanId)
            val periods = activePeriods(loanId)
            val open = periods.firstOrNull { it.status != PeriodStatus.PAID }
            if (open == null && req.newDueDate == null) throw PaymentRejectedException("Informe o novo vencimento.")
            req.newDueDate?.let {
                if (it.isBefore(loan.startDate)) throw PaymentRejectedException("O novo vencimento não pode ser anterior à data do empréstimo.")
            }

            val at = now()
            val terms = req.newInterest ?: loan.terms
            val oldAgreement = store.currentAgreement(loanId) ?: throw IllegalStateException("Acordo do empréstimo não encontrado.")
            val newDue = req.newDueDate ?: open!!.dueDate
            val anchorIndex = if (open != null) periods.indexOf(open) else periods.size

            store.supersedeAgreement(oldAgreement.id, at)
            val agreementId = store.addAgreement(loanId, req.receipt, newDue, anchorIndex, at)
            val renegId = store.addRenegotiation(loanId, loan.dueDate, newDue, loan.terms, terms, req.reason, at)
            if (terms != loan.terms) store.updateLoanTerms(loanId, terms)

            var dueAfter = loan.dueDate
            var statusAfter = loan.status
            if (open != null) {
                val calculated = InterestCalculator.expectedForPeriod(
                    chargeModel = loan.chargeModel,
                    terms = terms,
                    originalPrincipalCents = loan.originalPrincipalCents,
                    currentPrincipalCents = open.principalBaseCents,
                    installmentCount = loan.installmentCount,
                    periodIndex = anchorIndex
                )
                val amounts = CommitmentPlanner.amounts(req.receipt, calculated, remaining)
                val expectedInterest = maxOf(open.paidCents, amounts.interestCents)          // nunca abaixo do já recebido
                val agreedPrincipal = maxOf(open.paidPrincipalCents, amounts.principalCents)
                val expectedPrincipal = CommitmentPlanner.effectiveExpectedPrincipal(agreedPrincipal, open.paidPrincipalCents, remaining)
                val status = LoanLedger.commitmentStatus(expectedInterest, open.paidCents, expectedPrincipal, open.paidPrincipalCents)
                store.updateCommitment(open.id, agreementId, req.receipt.mode, calculated, agreedPrincipal)
                store.updatePeriod(open.id, PeriodUpdate(open.paidCents, open.paidPrincipalCents, expectedInterest, expectedPrincipal, status))
                if (newDue != open.dueDate) store.setPeriodDueDate(open.id, newDue)
                store.audit(
                    loanId, loan.personId, "PERIOD", open.id, "PERIOD_UPDATE",
                    obj("dueDate" to open.dueDate, "mode" to open.mode.name, "interestExpectedCents" to open.expectedCents,
                        "principalExpectedCents" to open.expectedPrincipalCents, "status" to open.status),
                    obj("dueDate" to newDue, "mode" to req.receipt.mode.name, "interestExpectedCents" to expectedInterest,
                        "principalExpectedCents" to expectedPrincipal, "status" to status), at
                )
                dueAfter = newDue
                if (status == PeriodStatus.PAID) {
                    val s = settle(loan, terms, periods, remaining, at)
                    dueAfter = s.due; statusAfter = s.status
                }
            } else {
                val agreement = AgreementState(agreementId, req.receipt, newDue, anchorIndex)
                dueAfter = createCommitment(loan, terms, agreement, periods, remaining, at)
                statusAfter = LoanStatus.ACTIVE
            }
            changeLoan(loan, dueAfter, statusAfter, at)

            store.audit(
                loanId, loan.personId, "RENEGOTIATION", renegId, "RENEGOTIATION",
                describe(oldAgreement.terms, loan.dueDate, loan.terms),
                obj(*describeFields(req.receipt, newDue, terms), "reason" to req.reason), at
            )
            renegId
        }

    private fun describe(receipt: ReceiptTerms, due: LocalDate, terms: InterestTerms) = obj(*describeFields(receipt, due, terms))

    private fun describeFields(receipt: ReceiptTerms, due: LocalDate, terms: InterestTerms): Array<Pair<String, Any?>> = arrayOf(
        "receiptMode" to receipt.mode.name, "principalInstallmentCents" to receipt.principalInstallmentCents,
        "freeAmountCents" to receipt.freeAmountCents, "dueDate" to due,
        "interestType" to terms.type.name, "fixedInterestCents" to terms.fixedCents, "interestRateBps" to terms.rateBps
    )

    /** Atualiza vencimento/situação do empréstimo e audita a mudança (old → new), se houver. */
    private suspend fun changeLoan(loan: LoanState, newDue: LocalDate, newStatus: String, at: Long) {
        if (newDue == loan.dueDate && newStatus == loan.status) return
        store.updateLoan(loan.id, newDue, newStatus)
        store.audit(
            loan.id, loan.personId, "LOAN", loan.id, "LOAN_UPDATE",
            obj("dueDate" to loan.dueDate, "status" to loan.status),
            obj("dueDate" to newDue, "status" to newStatus), at
        )
    }

    private suspend fun requireLoan(id: Long) =
        store.loan(id) ?: throw PaymentRejectedException("Empréstimo não encontrado.")

    private suspend fun activePeriods(loanId: Long) =
        store.periods(loanId).filter { it.status != PeriodStatus.CANCELED }
}
