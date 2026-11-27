package com.controlecredito.data.repository

import com.controlecredito.data.local.dao.CalendarDao
import com.controlecredito.data.local.dao.ReportDao
import com.controlecredito.domain.audit.AuditHistory
import com.controlecredito.domain.audit.AuditRaw
import com.controlecredito.domain.report.DueHistoryEntry
import com.controlecredito.domain.report.GeneralReport
import com.controlecredito.domain.report.GeneralTotals
import com.controlecredito.domain.report.LoanBrief
import com.controlecredito.domain.report.MonthlyLoaned
import com.controlecredito.domain.report.MonthlyReceipt
import com.controlecredito.domain.report.PersonPayment
import com.controlecredito.domain.report.PersonReport
import com.controlecredito.domain.report.PersonTotals
import com.controlecredito.domain.report.ReportBuilder
import com.controlecredito.domain.report.ReportPeriod
import com.controlecredito.domain.repository.ReportRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import javax.inject.Inject

class ReportRepositoryImpl @Inject constructor(
    private val reportDao: ReportDao,
    private val calendarDao: CalendarDao
) : ReportRepository {

    override fun observeGeneral(period: ReportPeriod, today: LocalDate): Flow<GeneralReport> {
        val zone = ZoneId.systemDefault()
        val from = period.start.toString(); val to = period.end.toString()
        val fromMs = period.startMillis(zone); val toMs = period.endMillisExclusive(zone)
        return combine(
            reportDao.observeTotals(from, to, fromMs, toMs),
            reportDao.observeMonthlyReceipts(fromMs, toMs),
            reportDao.observeMonthlyLoaned(from, to),
            calendarDao.observeOpenDue()
        ) { t, receipts, loaned, due ->
            ReportBuilder.general(
                GeneralTotals(
                    t.loanedInPeriodCents, t.principalReceivedCents, t.interestReceivedCents, t.totalReceivedCents,
                    t.loanCountInPeriod, t.principalOpenCents, t.interestPendingCents, t.activeLoanCount, t.totalLoanCount
                ),
                receipts.map { MonthlyReceipt(YearMonth.parse(it.month), it.interestCents, it.principalCents) },
                loaned.map { MonthlyLoaned(YearMonth.parse(it.month), it.loanedCents) },
                due.toDueItems(), today, period
            )
        }
    }

    override fun observePerson(personId: Long): Flow<PersonReport?> = combine(
        reportDao.observePersonTotals(personId),
        reportDao.observePersonLoans(personId),
        reportDao.observePersonPayments(personId),
        reportDao.observeDueHistory(personId),
        reportDao.observePersonAudit(personId)
    ) { t, loans, payments, history, audit ->
        if (t == null) null else ReportBuilder.person(
            PersonTotals(
                t.personId, t.name, t.loanedCents, t.principalPaidCents,
                t.interestReceivedCents, t.interestPendingCents, t.renegotiationCount
            ),
            loans.map { LoanBrief(it.id, LocalDate.parse(it.startDate), it.originalPrincipalCents) },
            payments.map {
                PersonPayment(
                    it.id, it.loanId,
                    Instant.ofEpochMilli(it.paymentDate).atZone(ZoneId.systemDefault()).toLocalDate(),
                    it.status == "REVERSED", it.interestCents, it.principalCents
                )
            },
            history.map { DueHistoryEntry(it.loanId, LocalDate.parse(it.dueDate), it.expectedCents, it.paidCents, it.status) },
            AuditHistory.build(audit.map { AuditRaw(it.id, it.loanId, it.entityType, it.entityId, it.operation, it.oldValue, it.newValue, it.createdAt) })
        )
    }
}
