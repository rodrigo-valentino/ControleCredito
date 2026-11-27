package com.controlecredito.data.repository

import com.controlecredito.data.local.dao.CommitmentDao
import com.controlecredito.data.local.dao.LoanDao
import com.controlecredito.data.local.dao.LoanListRow
import com.controlecredito.domain.finance.LoanCreator
import com.controlecredito.domain.model.LoanDueItem
import com.controlecredito.domain.model.LoanSummary
import com.controlecredito.domain.model.NewLoan
import com.controlecredito.domain.model.ReceiptMode
import com.controlecredito.domain.repository.LoanRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.LocalDate
import javax.inject.Inject

class LoanRepositoryImpl @Inject constructor(
    private val loanDao: LoanDao,
    private val commitmentDao: CommitmentDao,
    private val creator: LoanCreator
) : LoanRepository {

    override fun observeSummaries(): Flow<List<LoanSummary>> =
        loanDao.observeSummaries().map { rows -> rows.map { it.toDomain() } }

    override fun observeDueSchedule(loanId: Long): Flow<List<LoanDueItem>> =
        commitmentDao.observePeriods(loanId).map { rows ->
            rows.map { r ->
                LoanDueItem(
                    periodId = r.id,
                    dueDate = LocalDate.parse(r.dueDate),
                    mode = runCatching { ReceiptMode.valueOf(r.mode) }.getOrDefault(ReceiptMode.INTEREST_ONLY),
                    expectedInterestCents = r.expectedInterestCents,
                    paidInterestCents = r.paidInterestCents,
                    expectedPrincipalCents = r.expectedPrincipalCents,
                    paidPrincipalCents = r.paidPrincipalCents,
                    status = r.status
                )
            }
        }

    /** Empréstimo + acordo + primeiro compromisso + auditoria numa única transação (LoanCreator). */
    override suspend fun create(loan: NewLoan): Long = creator.create(loan)
}

private fun LoanListRow.toDomain() = LoanSummary(
    id, personId, personName, originalPrincipalCents, principalPaidCents,
    pendingInterestCents, interestReceivedCents, dueDate, status,
    receiptMode = receiptMode?.let { runCatching { ReceiptMode.valueOf(it) }.getOrNull() } ?: ReceiptMode.INTEREST_ONLY,
    nextInterestCents = nextInterestCents, nextPrincipalCents = nextPrincipalCents
)
