package com.controlecredito.domain.finance

import com.controlecredito.domain.model.InterestChargeModel
import com.controlecredito.domain.model.InterestFrequency
import com.controlecredito.domain.model.InterestType
import com.controlecredito.domain.model.NewLoan
import com.controlecredito.domain.model.ReceiptMode
import com.controlecredito.domain.model.ReceiptTerms
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class LoanSimulatorAndChargeModelTest {

    private val start = LocalDate.of(2026, 11, 1)
    private val firstDue = LocalDate.of(2026, 12, 1)

    @Test
    fun `capital inicial 1000 reais 10 por cento em 5 parcelas distribui 20 reais de juros por parcela`() {
        val loan = NewLoan(
            personId = 1,
            principalCents = 100_000,
            terms = InterestTerms(InterestType.PERCENTAGE, rateBps = 1_000, frequency = InterestFrequency.MONTHLY),
            startDate = start,
            firstDueDate = firstDue,
            receipt = ReceiptTerms(ReceiptMode.INTEREST_AND_PRINCIPAL, principalInstallmentCents = 20_000),
            chargeModel = InterestChargeModel.INITIAL_CAPITAL,
            installmentCount = 5
        )
        val sim = LoanSimulator.simulate(loan)

        assertFalse(sim.isRecurringOpenEnded)
        assertEquals(100_000L, sim.principalCents)
        assertEquals(10_000L, sim.totalInterestCents)
        assertEquals(110_000L, sim.totalExpectedCents)
        assertEquals(5, sim.installmentCount)
        assertEquals(22_000L, sim.estimatedInstallmentCents)
        assertEquals(listOf(2_000L, 2_000L, 2_000L, 2_000L, 2_000L), sim.installments.map { it.interestCents })
        assertEquals(listOf(20_000L, 20_000L, 20_000L, 20_000L, 20_000L), sim.installments.map { it.principalCents })
        assertEquals(LocalDate.of(2027, 4, 1), sim.installments.last().dueDate)
    }

    @Test
    fun `capital inicial preserva soma exata de centavos quando divisao tem resto`() {
        val loan = NewLoan(
            personId = 1,
            principalCents = 100_000,
            terms = InterestTerms(InterestType.FIXED, fixedCents = 10_000),
            startDate = start,
            firstDueDate = firstDue,
            receipt = ReceiptTerms(ReceiptMode.INTEREST_AND_PRINCIPAL),
            chargeModel = InterestChargeModel.INITIAL_CAPITAL,
            installmentCount = 3
        )
        val sim = LoanSimulator.simulate(loan)
        assertEquals(10_000L, sim.totalInterestCents)
        assertEquals(listOf(3_334L, 3_333L, 3_333L), sim.installments.map { it.interestCents })
        assertEquals(100_000L, sim.installments.sumOf { it.principalCents })
    }

    @Test
    fun `juros por parcela nao diminuem automaticamente apos pagamento de parcela no motor financeiro`() {
        val store = FakeLedgerStore()
        val loan = NewLoan(
            personId = 1,
            principalCents = 100_000,
            terms = InterestTerms(InterestType.PERCENTAGE, rateBps = 500), // 5% = R$ 50 sobre capital inicial
            startDate = start,
            firstDueDate = firstDue,
            receipt = ReceiptTerms(ReceiptMode.INTEREST_AND_PRINCIPAL, principalInstallmentCents = 25_000),
            chargeModel = InterestChargeModel.PER_INSTALLMENT,
            installmentCount = 4
        )
        val loanId = runSuspend { LoanCreator(store) { 10L }.create(loan) }
        val proc = PaymentProcessor(store) { 20L }

        // 1a parcela: juros R$ 50 + principal R$ 250 = R$ 300
        runSuspend { proc.receive(loanId, 30_000) }
        assertEquals(75_000L, store.principalRemaining())

        // 2a parcela: principal caiu para R$ 750, mas juros seguem R$ 50 (5% sobre capital contratado de R$ 1.000)
        val second = store.periods.last()
        assertEquals(5_000L, second.expected)
        assertEquals(25_000L, second.expectedPrin)
    }

    @Test
    fun `juros por periodo continua reduzindo base conforme principal amortizado`() {
        val store = FakeLedgerStore()
        val loan = NewLoan(
            personId = 1,
            principalCents = 100_000,
            terms = InterestTerms(InterestType.PERCENTAGE, rateBps = 1_000), // 10% sobre saldo vigente
            startDate = start,
            firstDueDate = firstDue,
            receipt = ReceiptTerms(ReceiptMode.INTEREST_AND_PRINCIPAL, principalInstallmentCents = 50_000),
            chargeModel = InterestChargeModel.PER_PERIOD
        )
        val loanId = runSuspend { LoanCreator(store) { 10L }.create(loan) }
        val proc = PaymentProcessor(store) { 20L }

        // 1a parcela: juros R$ 100 + principal R$ 500
        runSuspend { proc.receive(loanId, 60_000) }
        // 2a parcela: saldo restante R$ 500 -> 10% = R$ 50
        assertEquals(5_000L, store.periods.last().expected)
    }

    @Test
    fun `ferramenta auxiliar de parcela desejada calcula taxa compativel em capital inicial e por parcela`() {
        val initCap = LoanSimulator.solveForDesiredInstallment(
            principalCents = 100_000,
            desiredInstallmentCents = 22_000,
            installmentCount = 5,
            chargeModel = InterestChargeModel.INITIAL_CAPITAL,
            interestType = InterestType.PERCENTAGE,
            receiptMode = ReceiptMode.INTEREST_AND_PRINCIPAL
        ) as DesiredInstallmentResult.Solved
        assertEquals(1_000, initCap.rateBps) // 10%
        assertEquals(20_000L, initCap.principalInstallmentCents)

        val perInst = LoanSimulator.solveForDesiredInstallment(
            principalCents = 100_000,
            desiredInstallmentCents = 25_000,
            installmentCount = 5,
            chargeModel = InterestChargeModel.PER_INSTALLMENT,
            interestType = InterestType.PERCENTAGE,
            receiptMode = ReceiptMode.INTEREST_AND_PRINCIPAL
        ) as DesiredInstallmentResult.Solved
        assertEquals(500, perInst.rateBps) // 5% por parcela

        // Parcela menor que o principal deve ser rejeitada
        val invalid = LoanSimulator.solveForDesiredInstallment(
            principalCents = 100_000,
            desiredInstallmentCents = 10_000,
            installmentCount = 5,
            chargeModel = InterestChargeModel.INITIAL_CAPITAL,
            interestType = InterestType.PERCENTAGE,
            receiptMode = ReceiptMode.INTEREST_AND_PRINCIPAL
        )
        assertTrue(invalid is DesiredInstallmentResult.Unsupported)
    }
}
