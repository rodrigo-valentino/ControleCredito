package com.controlecredito.domain.report

import com.controlecredito.domain.calendar.DueItem
import com.controlecredito.domain.calendar.DueKind
import com.controlecredito.domain.model.ReceiptMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

class ReportBuilderTest {
    private val today = LocalDate.of(2026, 12, 15)
    private val dec = ReportPeriod(LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 31))

    // Dados SOMENTE de teste: simulam o que as consultas do Room devolveriam.
    private val totals = GeneralTotals(
        loanedInPeriodCents = 300_000, principalReceivedCents = 100_000, interestReceivedCents = 20_000,
        totalReceivedCents = 120_000, loanCountInPeriod = 3,
        principalOpenCents = 200_000, interestPendingCents = 14_000, activeLoanCount = 2, totalLoanCount = 3
    )

    private val due = listOf(
        DueItem(1, 1, 1, "Ana", DueKind.INTEREST, 10_000, LocalDate.of(2026, 12, 1)),    // vencido
        DueItem(2, 2, 2, "Bia", DueKind.PRINCIPAL, 5_000, LocalDate.of(2026, 12, 14)),   // vencido
        DueItem(3, 3, 2, "Bia", DueKind.INTEREST, 4_000, LocalDate.of(2026, 12, 15)),    // hoje: previsto
        DueItem(4, 4, 3, "Caio", DueKind.INTEREST, 4_000, LocalDate.of(2027, 1, 1))      // fora de dezembro
    )

    @Test fun `indicadores distintos - previsto no periodo e vencido na posicao atual`() {
        val r = ReportBuilder.general(totals, emptyList(), emptyList(), due, today, dec)
        assertEquals(300_000L, r.totalLoanedCents)
        assertEquals(200_000L, r.principalOpenCents)      // posição atual, não é o emprestado
        assertEquals(120_000L, r.totalReceivedCents)      // dinheiro efetivamente recebido
        assertEquals(15_000L, r.overdueCents)             // vencidos
        assertEquals(2, r.overdueCount)
        assertEquals(4_000L, r.plannedCents)              // previsto: só o que vence no período e não venceu
        assertEquals(1, r.plannedCount)
        assertEquals(14_000L, r.interestPendingCents)
    }

    @Test fun `previsto respeita o periodo e vencido nao depende dele`() {
        val jan = ReportPeriod(LocalDate.of(2027, 1, 1), LocalDate.of(2027, 1, 31))
        val r = ReportBuilder.general(totals, emptyList(), emptyList(), due, today, jan)
        assertEquals(4_000L, r.plannedCents)              // o de 01/01/2027
        assertEquals(15_000L, r.overdueCents)             // vencidos continuam, mesmo fora do período
        val today1 = ReportPeriod(today, today)
        assertEquals(4_000L, ReportBuilder.general(totals, emptyList(), emptyList(), due, today, today1).plannedCents)
    }

    @Test fun `previsto soma o valor combinado e nao o saldo da divida`() {
        val joao = DueItem(9, 9, 9, "João", ReceiptMode.INTEREST_ONLY, 10_000, 0, LocalDate.of(2026, 12, 20))
        val r = ReportBuilder.general(totals, emptyList(), emptyList(), listOf(joao), today, dec)
        assertEquals(10_000L, r.plannedCents)             // R$ 100 de juros; o principal de R$ 1.000 não entra
    }

    @Test fun `evolucao mensal une meses, ordena e respeita o periodo`() {
        val receipts = listOf(MonthlyReceipt(YearMonth.of(2026, 12), 10_000, 30_000), MonthlyReceipt(YearMonth.of(2026, 10), 5_000, 0))
        val loaned = listOf(MonthlyLoaned(YearMonth.of(2026, 10), 200_000), MonthlyLoaned(YearMonth.of(2026, 11), 100_000))
        val all = ReportPeriod(LocalDate.of(2026, 10, 1), LocalDate.of(2026, 12, 31))
        val r = ReportBuilder.general(totals, receipts, loaned, emptyList(), today, all)
        assertEquals(listOf(YearMonth.of(2026, 10), YearMonth.of(2026, 11), YearMonth.of(2026, 12)), r.monthly.map { it.month })
        assertEquals(200_000L, r.monthly[0].loanedCents)
        assertEquals(5_000L, r.monthly[0].receivedCents)
        assertEquals(0L, r.monthly[1].receivedCents)
        assertEquals(40_000L, r.monthly[2].receivedCents)
        val only = ReportBuilder.general(totals, receipts, loaned, emptyList(), today, dec)
        assertEquals(listOf(YearMonth.of(2026, 12)), only.monthly.map { it.month })
    }

    @Test fun `sem dados nao inventa nada`() {
        val zero = GeneralTotals(0, 0, 0, 0, 0, 0, 0, 0, 0)
        val r = ReportBuilder.general(zero, emptyList(), emptyList(), emptyList(), today, dec)
        assertEquals(0L, r.totalLoanedCents); assertEquals(0L, r.overdueCents); assertEquals(0L, r.plannedCents)
        assertTrue(r.monthly.isEmpty())
    }

    @Test fun `extrato com saldo de principal e estorno`() {
        val loans = listOf(LoanBrief(1, LocalDate.of(2026, 11, 1), 100_000))
        val pays = listOf(
            PersonPayment(11, 1, LocalDate.of(2026, 12, 1), false, 10_000, 0),
            PersonPayment(12, 1, LocalDate.of(2026, 12, 5), false, 0, 30_000),
            PersonPayment(13, 1, LocalDate.of(2026, 12, 6), true, 0, 10_000)   // estornado
        )
        val st = ReportBuilder.statement(loans, pays)
        assertEquals(listOf(StatementKind.LOAN, StatementKind.INTEREST, StatementKind.PRINCIPAL, StatementKind.PRINCIPAL), st.map { it.kind })
        assertEquals(listOf(100_000L, 100_000L, 70_000L, 70_000L), st.map { it.principalBalanceCents })
        assertTrue(st.last().reversed)
    }

    @Test fun `relatorio individual`() {
        val t = PersonTotals(7, "Ana", 100_000, 30_000, 10_000, 10_000, 0)
        val hist = listOf(
            DueHistoryEntry(1, LocalDate.of(2027, 1, 1), 10_000, 0, "PENDING"),
            DueHistoryEntry(1, LocalDate.of(2026, 12, 1), 10_000, 10_000, "PAID")
        )
        val r = ReportBuilder.person(t, listOf(LoanBrief(1, LocalDate.of(2026, 11, 1), 100_000)), emptyList(), hist)
        assertEquals(70_000L, r.principalRemainingCents)
        assertEquals(30_000L, r.amortizedCents)
        assertEquals(LocalDate.of(2026, 12, 1), r.dueHistory.first().dueDate) // ordenado
        assertEquals(1, r.statement.size)
    }

    @Test fun `extrato ordena emprestimo antes de pagamento no mesmo dia`() {
        val d = LocalDate.of(2026, 11, 1)
        val st = ReportBuilder.statement(listOf(LoanBrief(1, d, 50_000)), listOf(PersonPayment(1, 1, d, false, 0, 20_000)))
        assertEquals(listOf(StatementKind.LOAN, StatementKind.PRINCIPAL), st.map { it.kind })
        assertEquals(30_000L, st.last().principalBalanceCents)
    }
}
