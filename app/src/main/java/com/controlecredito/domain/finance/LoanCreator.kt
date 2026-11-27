package com.controlecredito.domain.finance

import com.controlecredito.domain.model.NewLoan
import javax.inject.Inject

/** Cria empréstimo + acordo + primeiro compromisso + auditoria, numa única transação. */
class LoanCreator(private val store: LedgerStore, private val now: () -> Long) {
    @Inject constructor(store: LedgerStore) : this(store, { System.currentTimeMillis() })

    suspend fun create(loan: NewLoan): Long = store.inTransaction {
        LoanValidator.validate(loan, isPersonActive = store.isPersonActive(loan.personId))
            ?.let { throw IllegalArgumentException(it) }
        val at = now()
        val terms = loan.terms
        val loanId = store.createLoan(loan, at)
        val agreementId = store.addAgreement(loanId, loan.receipt, loan.firstDueDate, 0, at)

        val calculated = InterestCalculator.expectedForPeriod(
            chargeModel = loan.chargeModel,
            terms = terms,
            originalPrincipalCents = loan.principalCents,
            currentPrincipalCents = loan.principalCents,
            installmentCount = loan.installmentCount,
            periodIndex = 0
        )
        val amounts = CommitmentPlanner.amounts(loan.receipt, calculated, loan.principalCents)
        val draft = PeriodDraft(loan.startDate, loan.firstDueDate, loan.firstDueDate, loan.principalCents, amounts.interestCents)
        val status = LoanLedger.commitmentStatus(amounts.interestCents, 0, amounts.principalCents, 0)
        store.addPeriod(
            loanId, draft,
            CommitmentDraft(agreementId, loan.receipt.mode, calculated, amounts.principalCents, amounts.principalCents),
            status
        )
        store.audit(
            loanId, loan.personId, "LOAN", loanId, "LOAN_CREATE", null,
            AuditJson.obj(
                "principalCents" to loan.principalCents,
                "chargeModel" to loan.chargeModel.name,
                "installmentCount" to loan.installmentCount,
                "interestType" to terms.type.name,
                "fixedInterestCents" to terms.fixedCents,
                "interestRateBps" to terms.rateBps,
                "frequency" to terms.frequency.name,
                "customPeriodDays" to terms.customDays,
                "startDate" to loan.startDate,
                "firstDueDate" to loan.firstDueDate,
                "receiptMode" to loan.receipt.mode.name,
                "principalInstallmentCents" to loan.receipt.principalInstallmentCents,
                "freeAmountCents" to loan.receipt.freeAmountCents,
                "firstReceiptCents" to amounts.totalCents
            ),
            at
        )
        loanId
    }
}
