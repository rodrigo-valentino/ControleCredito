package com.controlecredito.domain.report

import com.controlecredito.domain.calendar.DueItem
import com.controlecredito.domain.calendar.DueStatus
import java.time.LocalDate
import java.time.YearMonth

// ---- entradas (vindas de consultas ao Room) ----
/**
 * Entradas do relatório geral. "No período" = filtrado pelas datas; "posição atual" = retrato de hoje.
 */
data class GeneralTotals(
    val loanedInPeriodCents: Long,
    val principalReceivedCents: Long,
    val interestReceivedCents: Long,
    val totalReceivedCents: Long,
    val loanCountInPeriod: Int,
    val principalOpenCents: Long,
    val interestPendingCents: Long,
    val activeLoanCount: Int,
    val totalLoanCount: Int
)
data class MonthlyReceipt(val month: YearMonth, val interestCents: Long, val principalCents: Long)
data class MonthlyLoaned(val month: YearMonth, val loanedCents: Long)

data class PersonTotals(
    val personId: Long,
    val name: String,
    val loanedCents: Long,
    val principalPaidCents: Long,
    val interestReceivedCents: Long,
    val interestPendingCents: Long,
    val renegotiationCount: Int
)
data class LoanBrief(val id: Long, val startDate: LocalDate, val originalPrincipalCents: Long)
data class PersonPayment(val id: Long, val loanId: Long, val date: LocalDate, val reversed: Boolean, val interestCents: Long, val principalCents: Long)
data class DueHistoryEntry(val loanId: Long, val dueDate: LocalDate, val expectedCents: Long, val paidCents: Long, val status: String)

// ---- saídas ----
data class MonthlySummary(val month: YearMonth, val loanedCents: Long, val interestReceivedCents: Long, val principalReceivedCents: Long) {
    val receivedCents: Long get() = interestReceivedCents + principalReceivedCents
}

/** Indicadores distintos: emprestado, em aberto, recebido, pendente, previsto e vencido nunca se misturam. */
data class GeneralReport(
    val period: ReportPeriod,
    // no período
    val totalLoanedCents: Long,
    val principalReceivedCents: Long,
    val interestReceivedCents: Long,
    val totalReceivedCents: Long,
    val plannedCents: Long,
    val plannedCount: Int,
    val loanCountInPeriod: Int,
    // posição atual
    val principalOpenCents: Long,
    val interestPendingCents: Long,
    val overdueCents: Long,
    val overdueCount: Int,
    val activeLoanCount: Int,
    val totalLoanCount: Int,
    val monthly: List<MonthlySummary>
)

enum class StatementKind { LOAN, INTEREST, PRINCIPAL }

data class StatementLine(
    val date: LocalDate,
    val kind: StatementKind,
    val loanId: Long,
    val amountCents: Long,
    val principalBalanceCents: Long,
    val reversed: Boolean
)

data class PersonReport(
    val personId: Long,
    val name: String,
    val loanedCents: Long,
    val amortizedCents: Long,
    val principalRemainingCents: Long,
    val interestReceivedCents: Long,
    val interestPendingCents: Long,
    val renegotiationCount: Int,
    val statement: List<StatementLine>,
    val dueHistory: List<DueHistoryEntry>,
    val history: List<com.controlecredito.domain.audit.AuditEntry> = emptyList()
)

object ReportBuilder {

    fun general(
        t: GeneralTotals,
        receipts: List<MonthlyReceipt>,
        loaned: List<MonthlyLoaned>,
        dueItems: List<DueItem>,
        today: LocalDate,
        period: ReportPeriod
    ): GeneralReport {
        // vencidos: posição atual (tudo que já passou do vencimento e segue pendente)
        val overdue = dueItems.filter { it.status(today) == DueStatus.OVERDUE }
        // previstos: o que está combinado receber com vencimento dentro do período e ainda não venceu
        val planned = dueItems.filter { it.dueDate in period && it.status(today) != DueStatus.OVERDUE }
        val inRange = { m: YearMonth -> !m.isBefore(YearMonth.from(period.start)) && !m.isAfter(YearMonth.from(period.end)) }
        val months = (receipts.map { it.month } + loaned.map { it.month }).filter(inRange).toSortedSet()
        val monthly = months.map { m ->
            MonthlySummary(
                m,
                loaned.filter { it.month == m }.sumOf { it.loanedCents },
                receipts.filter { it.month == m }.sumOf { it.interestCents },
                receipts.filter { it.month == m }.sumOf { it.principalCents }
            )
        }
        return GeneralReport(
            period = period,
            totalLoanedCents = t.loanedInPeriodCents,
            principalReceivedCents = t.principalReceivedCents,
            interestReceivedCents = t.interestReceivedCents,
            totalReceivedCents = t.totalReceivedCents,
            plannedCents = planned.sumOf { it.amountCents },
            plannedCount = planned.size,
            loanCountInPeriod = t.loanCountInPeriod,
            principalOpenCents = t.principalOpenCents,
            interestPendingCents = t.interestPendingCents,
            overdueCents = overdue.sumOf { it.amountCents },
            overdueCount = overdue.size,
            activeLoanCount = t.activeLoanCount,
            totalLoanCount = t.totalLoanCount,
            monthly = monthly
        )
    }

    fun person(
        t: PersonTotals, loans: List<LoanBrief>, payments: List<PersonPayment>, history: List<DueHistoryEntry>,
        audit: List<com.controlecredito.domain.audit.AuditEntry> = emptyList()
    ) =
        PersonReport(
            personId = t.personId, name = t.name,
            loanedCents = t.loanedCents, amortizedCents = t.principalPaidCents,
            principalRemainingCents = t.loanedCents - t.principalPaidCents,
            interestReceivedCents = t.interestReceivedCents, interestPendingCents = t.interestPendingCents,
            renegotiationCount = t.renegotiationCount,
            statement = statement(loans, payments),
            dueHistory = history.sortedWith(compareBy({ it.dueDate }, { it.loanId })),
            history = audit
        )

    /** Extrato cronológico com saldo de principal; pagamentos estornados aparecem, mas não movimentam o saldo. */
    fun statement(loans: List<LoanBrief>, payments: List<PersonPayment>): List<StatementLine> {
        data class Ev(val date: LocalDate, val order: Int, val id: Long, val line: (Long) -> Pair<StatementLine, Long>)
        val events = mutableListOf<Ev>()
        loans.forEach { l ->
            events += Ev(l.startDate, 0, l.id) { bal ->
                val nb = bal + l.originalPrincipalCents
                StatementLine(l.startDate, StatementKind.LOAN, l.id, l.originalPrincipalCents, nb, false) to nb
            }
        }
        payments.forEach { p ->
            if (p.interestCents > 0) events += Ev(p.date, 1, p.id) { bal ->
                StatementLine(p.date, StatementKind.INTEREST, p.loanId, p.interestCents, bal, p.reversed) to bal
            }
            if (p.principalCents > 0) events += Ev(p.date, 1, p.id) { bal ->
                val nb = if (p.reversed) bal else bal - p.principalCents
                StatementLine(p.date, StatementKind.PRINCIPAL, p.loanId, p.principalCents, nb, p.reversed) to nb
            }
        }
        var balance = 0L
        return events.sortedWith(compareBy({ it.date }, { it.order }, { it.id })).map { e ->
            val (line, nb) = e.line(balance); balance = nb; line
        }
    }
}
