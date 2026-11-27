package com.controlecredito.data.repository

import androidx.room.withTransaction
import com.controlecredito.core.database.AppDatabase
import com.controlecredito.data.local.dao.AuditLogDao
import com.controlecredito.data.local.dao.CommitmentDao
import com.controlecredito.data.local.dao.InterestPeriodDao
import com.controlecredito.data.local.dao.LoanDao
import com.controlecredito.data.local.dao.PaymentDao
import com.controlecredito.data.local.dao.PersonDao
import com.controlecredito.data.local.dao.RenegotiationDao
import com.controlecredito.data.local.entity.AgreementEntity
import com.controlecredito.data.local.entity.AuditLogEntity
import com.controlecredito.data.local.entity.CommitmentEntity
import com.controlecredito.data.local.entity.InterestPeriodEntity
import com.controlecredito.data.local.entity.LoanEntity
import com.controlecredito.data.local.entity.PaymentAllocationEntity
import com.controlecredito.data.local.entity.PaymentEntity
import com.controlecredito.data.local.entity.RenegotiationEntity
import com.controlecredito.domain.finance.AgreementState
import com.controlecredito.domain.finance.AllocationDraft
import com.controlecredito.domain.finance.AllocationState
import com.controlecredito.domain.finance.CommitmentDraft
import com.controlecredito.domain.finance.InterestTerms
import com.controlecredito.domain.finance.LedgerStore
import com.controlecredito.domain.finance.LoanState
import com.controlecredito.domain.finance.PeriodDraft
import com.controlecredito.domain.finance.PeriodState
import com.controlecredito.domain.finance.PeriodUpdate
import com.controlecredito.domain.finance.ReceivedPayment
import com.controlecredito.domain.model.LoanStatus
import com.controlecredito.domain.model.NewLoan
import com.controlecredito.domain.model.PaymentStatus
import com.controlecredito.domain.model.PeriodStatus
import com.controlecredito.domain.model.ReceiptMode
import com.controlecredito.domain.model.ReceiptTerms
import java.time.LocalDate
import javax.inject.Inject

class RoomLedgerStore @Inject constructor(
    private val db: AppDatabase,
    private val personDao: PersonDao,
    private val loanDao: LoanDao,
    private val periodDao: InterestPeriodDao,
    private val commitmentDao: CommitmentDao,
    private val paymentDao: PaymentDao,
    private val renegotiationDao: RenegotiationDao,
    private val auditDao: AuditLogDao
) : LedgerStore {

    override suspend fun <T> inTransaction(block: suspend () -> T): T = db.withTransaction { block() }

    override suspend fun isPersonActive(personId: Long): Boolean = personDao.getById(personId)?.isActive == true

    // ---- empréstimo ----
    override suspend fun createLoan(loan: NewLoan, atMillis: Long): Long = loanDao.insert(
        LoanEntity(
            personId = loan.personId,
            originalPrincipalCents = loan.principalCents,
            interestType = loan.terms.type,
            fixedInterestCents = loan.terms.fixedCents,
            interestRateBps = loan.terms.rateBps,
            frequency = loan.terms.frequency,
            customPeriodDays = loan.terms.customDays,
            startDate = loan.startDate.toString(),
            dueDate = loan.firstDueDate.toString(),
            notes = loan.notes,
            status = LoanStatus.ACTIVE,
            createdAt = atMillis,
            chargeModel = loan.chargeModel,
            installmentCount = loan.installmentCount
        )
    )

    override suspend fun loan(loanId: Long): LoanState? = loanDao.getById(loanId)?.toState()

    override suspend fun updateLoan(loanId: Long, dueDate: LocalDate, status: String) =
        loanDao.updateDueAndStatus(loanId, dueDate.toString(), status)

    override suspend fun updateLoanTerms(loanId: Long, terms: InterestTerms) =
        loanDao.updateTerms(loanId, terms.type, terms.fixedCents, terms.rateBps, terms.frequency, terms.customDays)

    // ---- períodos / compromissos ----
    override suspend fun periods(loanId: Long): List<PeriodState> = commitmentDao.getPeriods(loanId).map {
        PeriodState(
            id = it.id, dueDate = LocalDate.parse(it.dueDate),
            expectedCents = it.expectedInterestCents, paidCents = it.paidInterestCents, status = it.status,
            principalBaseCents = it.principalBaseCents, mode = ReceiptMode.valueOf(it.mode),
            calculatedInterestCents = it.calculatedInterestCents, agreedPrincipalCents = it.agreedPrincipalCents,
            expectedPrincipalCents = it.expectedPrincipalCents, paidPrincipalCents = it.paidPrincipalCents
        )
    }

    override suspend fun addPeriod(loanId: Long, draft: PeriodDraft, commitment: CommitmentDraft, status: String): Long {
        val now = System.currentTimeMillis()
        val id = periodDao.insert(
            InterestPeriodEntity(
                loanId = loanId,
                periodStart = draft.periodStart.toString(),
                periodEnd = draft.periodEnd.toString(),
                dueDate = draft.dueDate.toString(),
                principalBaseCents = draft.principalBaseCents,
                interestExpectedCents = draft.interestExpectedCents,
                status = status,
                createdAt = now
            )
        )
        commitmentDao.insert(
            CommitmentEntity(
                periodId = id, loanId = loanId, agreementId = commitment.agreementId, mode = commitment.mode.name,
                calculatedInterestCents = commitment.calculatedInterestCents,
                agreedPrincipalCents = commitment.agreedPrincipalCents,
                expectedPrincipalCents = commitment.expectedPrincipalCents,
                paidPrincipalCents = 0, createdAt = now
            )
        )
        return id
    }

    override suspend fun updatePeriod(periodId: Long, update: PeriodUpdate) {
        periodDao.updateAmounts(periodId, update.paidInterestCents, update.expectedInterestCents, update.status)
        commitmentDao.updatePrincipal(periodId, update.paidPrincipalCents, update.expectedPrincipalCents)
    }

    override suspend fun updateCommitment(
        periodId: Long, agreementId: Long, mode: ReceiptMode, calculatedInterestCents: Long, agreedPrincipalCents: Long
    ) = commitmentDao.updateMeta(periodId, agreementId, mode.name, calculatedInterestCents, agreedPrincipalCents)

    override suspend fun setPeriodDueDate(periodId: Long, dueDate: LocalDate) = periodDao.setDueDate(periodId, dueDate.toString())

    override suspend fun cancelPeriod(periodId: Long) = periodDao.setStatus(periodId, PeriodStatus.CANCELED)

    // ---- acordos e renegociações ----
    override suspend fun currentAgreement(loanId: Long): AgreementState? = commitmentDao.currentAgreement(loanId)?.let {
        AgreementState(
            it.id,
            ReceiptTerms(ReceiptMode.valueOf(it.mode), it.principalInstallmentCents, it.freeAmountCents),
            LocalDate.parse(it.anchorDueDate), it.anchorIndex
        )
    }

    override suspend fun addAgreement(loanId: Long, terms: ReceiptTerms, anchorDueDate: LocalDate, anchorIndex: Int, atMillis: Long): Long =
        commitmentDao.insertAgreement(
            AgreementEntity(
                loanId = loanId, mode = terms.mode.name, principalInstallmentCents = terms.principalInstallmentCents,
                freeAmountCents = terms.freeAmountCents, anchorDueDate = anchorDueDate.toString(),
                anchorIndex = anchorIndex, createdAt = atMillis, supersededAt = null
            )
        )

    override suspend fun supersedeAgreement(agreementId: Long, atMillis: Long) = commitmentDao.supersede(agreementId, atMillis)

    override suspend fun addRenegotiation(
        loanId: Long, previousDue: LocalDate, newDue: LocalDate,
        previousTerms: InterestTerms, newTerms: InterestTerms, reason: String?, atMillis: Long
    ): Long = renegotiationDao.insert(
        RenegotiationEntity(
            loanId = loanId, previousDueDate = previousDue.toString(), newDueDate = newDue.toString(),
            previousInterestType = previousTerms.type, previousFixedInterestCents = previousTerms.fixedCents,
            previousInterestRateBps = previousTerms.rateBps, newInterestType = newTerms.type,
            newFixedInterestCents = newTerms.fixedCents, newInterestRateBps = newTerms.rateBps,
            reason = reason, createdAt = atMillis
        )
    )

    // ---- pagamentos ----
    override suspend fun principalPaid(loanId: Long): Long = paymentDao.principalPaid(loanId)

    override suspend fun lastReceivedPayment(loanId: Long): ReceivedPayment? =
        paymentDao.lastReceived(loanId)?.let { p ->
            ReceivedPayment(
                p.id,
                paymentDao.allocationsOf(p.id).map { AllocationState(it.allocationType, it.interestPeriodId, it.amountCents) }
            )
        }

    override suspend fun addPayment(
        loanId: Long, totalCents: Long, dateMillis: Long, notes: String?, allocations: List<AllocationDraft>
    ): Long {
        check(allocations.sumOf { it.amountCents } == totalCents) { "Soma das alocações difere do pagamento." }
        val id = paymentDao.insert(
            PaymentEntity(
                loanId = loanId, totalAmountCents = totalCents, paymentDate = dateMillis,
                notes = notes, status = PaymentStatus.RECEIVED, createdAt = dateMillis
            )
        )
        paymentDao.insertAllocations(
            allocations.map {
                PaymentAllocationEntity(paymentId = id, interestPeriodId = it.periodId, allocationType = it.type, amountCents = it.amountCents)
            }
        )
        return id
    }

    override suspend fun markPaymentReversed(paymentId: Long) = paymentDao.setStatus(paymentId, PaymentStatus.REVERSED)

    override suspend fun audit(
        loanId: Long, personId: Long, entityType: String, entityId: Long,
        operation: String, oldValue: String?, newValue: String?, atMillis: Long
    ) {
        auditDao.insert(
            AuditLogEntity(
                loanId = loanId, personId = personId, entityType = entityType, entityId = entityId,
                operation = operation, oldValue = oldValue, newValue = newValue, createdAt = atMillis
            )
        )
    }
}

private fun LoanEntity.toState() = LoanState(
    id = id, personId = personId, originalPrincipalCents = originalPrincipalCents,
    terms = InterestTerms(interestType, fixedInterestCents, interestRateBps, frequency, customPeriodDays),
    startDate = LocalDate.parse(startDate), dueDate = LocalDate.parse(dueDate), status = status,
    chargeModel = chargeModel, installmentCount = installmentCount
)
