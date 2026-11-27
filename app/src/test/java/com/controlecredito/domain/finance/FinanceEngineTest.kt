package com.controlecredito.domain.finance

import com.controlecredito.domain.model.InterestFrequency
import com.controlecredito.domain.model.InterestType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.time.LocalDate

class FinanceEngineTest {

    private val fixed100 = InterestTerms(InterestType.FIXED, fixedCents = 10_000)
    private val pct2 = InterestTerms(InterestType.PERCENTAGE, rateBps = 200)

    @Test fun `juros fixos de 100 reais`() =
        assertEquals(10_000L, InterestCalculator.expected(fixed100, 100_000))

    @Test fun `2 por cento sobre 2000 reais`() =
        assertEquals(4_000L, InterestCalculator.expected(pct2, 200_000))

    @Test fun `percentual usa o principal vigente no inicio do periodo`() {
        assertEquals(2_000L, InterestCalculator.expected(pct2, 100_000))
        assertEquals(1_400L, InterestCalculator.expected(pct2, 70_000))
    }

    @Test fun `arredondamento meio para cima`() {
        val t = InterestTerms(InterestType.PERCENTAGE, rateBps = 50)
        assertEquals(5L, InterestCalculator.expected(t, 1_090)) // 5,45
        assertEquals(6L, InterestCalculator.expected(t, 1_100)) // 5,50
    }

    @Test fun `receber 100 de juros nao altera o principal`() {
        val alloc = PaymentAllocator.interestOnly(10_000, pendingInterestCents = 10_000)
        assertEquals(100_000L, PaymentAllocator.newPrincipal(100_000, alloc))
        assertTrue(PaymentAllocator.isBalanced(10_000, alloc))
    }

    @Test fun `receber 300 do principal leva de 1000 para 700`() {
        val alloc = PaymentAllocator.principalOnly(30_000, 100_000)
        assertEquals(70_000L, PaymentAllocator.newPrincipal(100_000, alloc))
    }

    @Test fun `pagamento parcial de juros mantem 50 pendentes`() {
        val alloc = PaymentAllocator.interestOnly(5_000, 10_000)
        val paid = alloc.sumOf { it.amountCents }
        assertEquals(5_000L, LoanCalculator.pendingInterest(10_000, paid))
        assertFalse(LoanCalculator.isPeriodSettled(10_000, paid))
    }

    @Test fun `quitar os juros libera o proximo periodo`() =
        assertTrue(LoanCalculator.isPeriodSettled(10_000, 10_000))

    @Test fun `nao aceita receber mais do que o devido`() {
        try { PaymentAllocator.interestOnly(10_001, 10_000); fail() } catch (_: PaymentRejectedException) {}
        try { PaymentAllocator.principalOnly(100_001, 100_000); fail() } catch (_: PaymentRejectedException) {}
        try { PaymentAllocator.interestOnly(0, 10_000); fail() } catch (_: PaymentRejectedException) {}
    }

    @Test fun `proximo vencimento mensal 01-12-2026 vira 01-01-2027`() =
        assertEquals(LocalDate.of(2027, 1, 1),
            DueDateCalculator.dueDate(LocalDate.of(2026, 12, 1), fixed100, 1))

    @Test fun `dia 31 preserva o dia quando o mes permite`() {
        val first = LocalDate.of(2027, 1, 31)
        assertEquals(LocalDate.of(2027, 2, 28), DueDateCalculator.dueDate(first, fixed100, 1))
        assertEquals(LocalDate.of(2027, 3, 31), DueDateCalculator.dueDate(first, fixed100, 2))
        assertEquals(LocalDate.of(2027, 4, 30), DueDateCalculator.dueDate(first, fixed100, 3))
    }

    @Test fun `ano bissexto fevereiro com 29 dias`() =
        assertEquals(LocalDate.of(2028, 2, 29),
            DueDateCalculator.dueDate(LocalDate.of(2028, 1, 31), fixed100, 1))

    @Test fun `mes de 30 dias para mes de 31`() {
        assertEquals(LocalDate.of(2027, 5, 30), DueDateCalculator.dueDate(LocalDate.of(2027, 4, 30), fixed100, 1))
        assertEquals(LocalDate.of(2027, 6, 30), DueDateCalculator.dueDate(LocalDate.of(2027, 5, 31), fixed100, 1))
    }

    @Test fun `periodicidade diaria e personalizada`() {
        val daily = fixed100.copy(frequency = InterestFrequency.DAILY)
        val custom = fixed100.copy(frequency = InterestFrequency.CUSTOM, customDays = 15)
        val d = LocalDate.of(2026, 12, 1)
        assertEquals(LocalDate.of(2026, 12, 4), DueDateCalculator.dueDate(d, daily, 3))
        assertEquals(LocalDate.of(2026, 12, 31), DueDateCalculator.dueDate(d, custom, 2))
    }

    @Test fun `periodo guarda a base de calculo`() {
        val p = LoanCalculator.generatePeriod(
            pct2, LocalDate.of(2026, 11, 1), LocalDate.of(2026, 12, 1), 1, principalBaseCents = 70_000
        )
        assertEquals(70_000L, p.principalBaseCents)
        assertEquals(1_400L, p.interestExpectedCents)
        assertEquals(LocalDate.of(2026, 12, 1), p.periodStart)
        assertEquals(LocalDate.of(2027, 1, 1), p.dueDate)
    }
}
