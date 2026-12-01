package com.controlecredito.domain.finance

import com.controlecredito.domain.audit.AuditCategory
import com.controlecredito.domain.audit.AuditHistory
import com.controlecredito.domain.audit.AuditRaw
import com.controlecredito.domain.model.InterestType
import com.controlecredito.domain.model.LoanStatus
import com.controlecredito.domain.model.PaymentStatus
import com.controlecredito.domain.model.PeriodStatus
import com.controlecredito.domain.model.Person
import com.controlecredito.domain.model.PersonSummary
import com.controlecredito.domain.model.ReceiptMode
import com.controlecredito.domain.model.ReceiptTerms
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.time.LocalDate

class QuickPaymentsAndSmartClientTest {

    private val terms = InterestTerms(InterestType.FIXED, fixedCents = 10_000)

    @Test
    fun `quitar divida liquida principal e juros em transacao unica com auditoria e permite estorno integral`() {
        val store = FakeLedgerStore()
        store.seed(
            original = 100_000,
            terms = terms,
            start = LocalDate.of(2026, 11, 1),
            firstDue = LocalDate.of(2026, 12, 1),
            receipt = ReceiptTerms(ReceiptMode.INTEREST_AND_PRINCIPAL, principalInstallmentCents = 20_000)
        )
        val processor = PaymentProcessor(store) { 5_000L }

        val paymentId = runSuspend { processor.payoff(1) }
        assertTrue(paymentId > 0)
        assertEquals(LoanStatus.PAID, store.loan!!.status)
        assertEquals(0L, store.principalRemaining())
        assertEquals(PeriodStatus.PAID, store.periods.first().status)
        assertEquals(1, store.payments.size)
        assertEquals(110_000L, store.payments.first().allocs.sumOf { it.amountCents })
        assertTrue("PAYMENT_PAYOFF" in store.audits)

        // Estorno da quitação deve desfazer integralmente juros e principal e voltar o empréstimo para ACTIVE
        runSuspend { processor.reverseLastPayment(1) }
        assertEquals(PaymentStatus.REVERSED, store.payments.first().status)
        assertEquals(LoanStatus.ACTIVE, store.loan!!.status)
        assertEquals(100_000L, store.principalRemaining())
        assertEquals(PeriodStatus.PENDING, store.periods.first().status)
        assertEquals(10_000L, store.periods.first().expected - store.periods.first().paid)
    }

    @Test
    fun `quitar divida ja quitada e rejeitado`() {
        val store = FakeLedgerStore()
        store.seed(50_000, terms, LocalDate.of(2026, 11, 1), LocalDate.of(2026, 12, 1))
        val processor = PaymentProcessor(store) { 1_000L }
        runSuspend { processor.payoff(1) }

        try {
            runSuspend { processor.payoff(1) }
            fail("Deveria rejeitar quitação de empréstimo já quitado")
        } catch (_: PaymentRejectedException) {
            // esperado
        }
    }

    @Test
    fun `AuditHistory classifica PAYMENT_PAYOFF na categoria Pagamentos`() {
        val entry = AuditHistory.entry(
            AuditRaw(
                id = 1,
                loanId = 1,
                entityType = "PAYMENT",
                entityId = 1,
                operation = "PAYMENT_PAYOFF",
                oldValue = """{"principalRemainingCents":100000,"interestPendingCents":10000}""",
                newValue = """{"amountCents":110000,"principalCents":100000,"interestCents":10000}""",
                createdAt = 100L
            )
        )
        assertEquals(AuditCategory.PAYMENT, entry.category)
        assertEquals("Quitação da dívida", entry.title)
    }

    @Test
    fun `PersonSummary formata resumo de emprestimos para exibicao na busca inteligente`() {
        val ativo = PersonSummary(Person(1, "João da Silva"), totalLoans = 2, activeLoans = 1, lastActivityAt = 200)
        val quitado = PersonSummary(Person(2, "Joãozinho"), totalLoans = 1, activeLoans = 0, lastActivityAt = 100)
        val novo = PersonSummary(Person(3, "Maria"), totalLoans = 0, activeLoans = 0, lastActivityAt = 50)

        assertEquals("2 empréstimos · 1 em aberto", ativo.loanSummaryText)
        assertEquals("1 empréstimo · Quitado", quitado.loanSummaryText)
        assertEquals("Sem empréstimos", novo.loanSummaryText)
    }
}
