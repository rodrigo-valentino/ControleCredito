package com.controlecredito.domain.finance

import com.controlecredito.domain.model.InterestType
import com.controlecredito.domain.model.LoanStatus
import com.controlecredito.domain.model.PeriodStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.time.LocalDate

class PaymentProcessorTest {
    private val fixed100 = InterestTerms(InterestType.FIXED, fixedCents = 10_000)
    private val pct2 = InterestTerms(InterestType.PERCENTAGE, rateBps = 200)

    private fun setup(original: Long = 100_000, terms: InterestTerms = fixed100, firstDue: LocalDate = LocalDate.of(2026, 12, 1)):
        Pair<FakeLedgerStore, PaymentProcessor> {
        val s = FakeLedgerStore().also { it.seed(original, terms, LocalDate.of(2026, 11, 1), firstDue) }
        return s to PaymentProcessor(s) { 1L }
    }
    private fun remaining(s: FakeLedgerStore) = s.loan!!.originalPrincipalCents - runSuspend { s.principalPaid(1) }
    private fun active(s: FakeLedgerStore) = s.periods.filter { it.status != PeriodStatus.CANCELED }

    @Test fun `receber 100 de juros mantem principal 1000 e cria proximo periodo`() {
        val (s, p) = setup()
        runSuspend { p.payInterest(1, 10_000) }
        assertEquals(100_000L, remaining(s))
        assertEquals(PeriodStatus.PAID, s.periods[0].status)
        assertEquals(2, active(s).size)
        assertEquals(LocalDate.of(2027, 1, 1), s.loan!!.dueDate)
        assertEquals(10_000L, s.periods[1].expected)
    }

    @Test fun `receber 300 do principal leva para 700`() {
        val (s, p) = setup()
        runSuspend { p.payPrincipal(1, 30_000) }
        assertEquals(70_000L, remaining(s))
        assertEquals(PeriodStatus.PENDING, s.periods[0].status) // juros do periodo atual intactos
        assertEquals(10_000L, s.periods[0].expected)
    }

    @Test fun `juros parciais de 50 deixam 50 pendentes e nao geram periodo`() {
        val (s, p) = setup()
        runSuspend { p.payInterest(1, 5_000) }
        assertEquals(PeriodStatus.PARTIAL, s.periods[0].status)
        assertEquals(5_000L, s.periods[0].expected - s.periods[0].paid)
        assertEquals(1, s.periods.size)
        assertEquals(LocalDate.of(2026, 12, 1), s.loan!!.dueDate)
        runSuspend { p.payInterest(1, 5_000) } // quitando o restante
        assertEquals(2, s.periods.size)
    }

    @Test fun `percentual do proximo periodo usa o principal vigente na geracao`() {
        val (s, p) = setup(original = 200_000, terms = pct2)
        assertEquals(4_000L, s.periods[0].expected)
        runSuspend { p.payPrincipal(1, 100_000) }       // principal 2000 -> 1000
        runSuspend { p.payInterest(1, 4_000) }           // quita periodo 1 (base preservada: 4000)
        assertEquals(4_000L, s.periods[0].expected)
        assertEquals(2_000L, s.periods[1].expected)      // 2% de 1000
    }

    @Test fun `rejeita valores acima do devido e deixa tudo intacto`() {
        val (s, p) = setup()
        for (op in listOf<suspend () -> Unit>(
            { p.payInterest(1, 10_001) }, { p.payPrincipal(1, 100_001) }, { p.payInterest(1, 0) }, { p.payPrincipal(1, -5) }
        )) {
            try { runSuspend(op); fail() } catch (e: PaymentRejectedException) {}
        }
        assertTrue(s.payments.isEmpty())
        assertEquals(1, s.periods.size)
    }

    @Test fun `estornar juros reabre o periodo cancela o gerado e restaura o vencimento`() {
        val (s, p) = setup()
        runSuspend { p.payInterest(1, 10_000) }
        runSuspend { p.reverseLastPayment(1) }
        assertEquals(PeriodStatus.PENDING, s.periods[0].status)
        assertEquals(0L, s.periods[0].paid)
        assertEquals(PeriodStatus.CANCELED, s.periods[1].status)
        assertEquals(LocalDate.of(2026, 12, 1), s.loan!!.dueDate)
        assertEquals(1, s.payments.size) // historico preservado, nada apagado
        // quitar de novo regenera o periodo com o mesmo vencimento
        runSuspend { p.payInterest(1, 10_000) }
        assertEquals(LocalDate.of(2027, 1, 1), active(s).last().dueDate)
        assertEquals(3, s.periods.size)
    }

    @Test fun `estornar principal recalcula o saldo`() {
        val (s, p) = setup()
        runSuspend { p.payPrincipal(1, 30_000) }
        runSuspend { p.reverseLastPayment(1) }
        assertEquals(100_000L, remaining(s))
    }

    @Test fun `estorno so do ultimo pagamento e sem pagamentos e rejeitado`() {
        val (s, p) = setup()
        try { runSuspend { p.reverseLastPayment(1) }; fail() } catch (e: PaymentRejectedException) {}
        runSuspend { p.payPrincipal(1, 30_000) }
        runSuspend { p.payInterest(1, 10_000) }
        runSuspend { p.reverseLastPayment(1) } // estorna o de juros primeiro
        assertEquals(70_000L, remaining(s))
        runSuspend { p.reverseLastPayment(1) } // depois o de principal
        assertEquals(100_000L, remaining(s))
        try { runSuspend { p.reverseLastPayment(1) }; fail() } catch (e: PaymentRejectedException) {}
    }

    @Test fun `quitacao total encerra o emprestimo e o estorno reabre`() {
        val (s, p) = setup()
        runSuspend { p.payPrincipal(1, 100_000) }
        assertEquals(LoanStatus.ACTIVE, s.loan!!.status) // ainda ha juros do periodo
        runSuspend { p.payInterest(1, 10_000) }
        assertEquals(LoanStatus.PAID, s.loan!!.status)
        assertEquals(1, s.periods.size)                  // sem novo periodo
        try { runSuspend { p.payInterest(1, 1) }; fail() } catch (e: PaymentRejectedException) {}
        runSuspend { p.reverseLastPayment(1) }
        assertEquals(LoanStatus.ACTIVE, s.loan!!.status)
    }

    @Test fun `renovacao mensal em meses de 28 29 30 e 31 dias`() {
        val (s, p) = setup(firstDue = LocalDate.of(2027, 1, 31))
        repeat(3) { runSuspend { p.payInterest(1, 10_000) } }
        assertEquals(
            listOf(LocalDate.of(2027, 1, 31), LocalDate.of(2027, 2, 28), LocalDate.of(2027, 3, 31), LocalDate.of(2027, 4, 30)),
            s.periods.map { it.dueDate }
        )
        val (s2, p2) = setup(firstDue = LocalDate.of(2028, 1, 31)) // ano bissexto
        runSuspend { p2.payInterest(1, 10_000) }
        assertEquals(LocalDate.of(2028, 2, 29), s2.periods[1].dueDate)
    }

    @Test fun `toda operacao financeira gera auditoria com old e new`() {
        val (s, p) = setup()
        runSuspend { p.payInterest(1, 10_000) }   // quita: cria periodo e muda vencimento
        runSuspend { p.payPrincipal(1, 1_000) }
        runSuspend { p.reverseLastPayment(1) }
        runSuspend { p.reverseLastPayment(1) }    // estorna o de juros: reabre, cancela, restaura vencimento
        val ops = s.audits
        for (op in listOf("PAYMENT_INTEREST", "PERIOD_CREATE", "LOAN_UPDATE", "PAYMENT_PRINCIPAL", "REVERSAL",
            "PERIOD_UPDATE", "PERIOD_CANCEL")) assertTrue("falta $op", op in ops)
        // newValue sempre presente; oldValue presente em tudo que e alteracao (nao criacao)
        assertTrue(s.auditLog.all { it.new != null })
        assertTrue(s.auditLog.filter { !it.op.endsWith("_CREATE") }.all { it.old != null })
        val lu = s.auditLog.first { it.op == "LOAN_UPDATE" }
        assertEquals("""{"dueDate":"2026-12-01","status":"ACTIVE"}""", lu.old)
        assertEquals("""{"dueDate":"2027-01-01","status":"ACTIVE"}""", lu.new)
        val pay = s.auditLog.first { it.op == "PAYMENT_INTEREST" }
        assertTrue(pay.old!!.contains("\"periodStatus\":\"PENDING\""))
        assertTrue(pay.new!!.contains("\"periodStatus\":\"PAID\""))
    }

    @Test fun `emprestimo sem juros nasce com periodo quitado e quita pelo principal`() {
        val (s, p) = setup(terms = InterestTerms(InterestType.FIXED, fixedCents = 0))
        assertEquals(PeriodStatus.PAID, s.periods[0].status)
        try { runSuspend { p.payInterest(1, 1) }; fail() } catch (e: PaymentRejectedException) {}
        runSuspend { p.payPrincipal(1, 40_000) }
        assertEquals(LoanStatus.ACTIVE, s.loan!!.status)
        runSuspend { p.payPrincipal(1, 60_000) }
        assertEquals(LoanStatus.PAID, s.loan!!.status)
        assertEquals(1, s.periods.size) // nenhum periodo extra
        runSuspend { p.reverseLastPayment(1) }
        assertEquals(LoanStatus.ACTIVE, s.loan!!.status)
        assertEquals(60_000L, remaining(s))
    }

    @Test fun `periodo gerado com juros zero nasce quitado e nao encadeia novos periodos`() {
        // 1% sobre R$ 50 = R$ 0,50; amortiza ate sobrar R$ 0,10 => proximo periodo rende 0
        val (s, p) = setup(original = 5_000, terms = InterestTerms(InterestType.PERCENTAGE, rateBps = 100))
        runSuspend { p.payPrincipal(1, 4_990) }
        runSuspend { p.payInterest(1, 50) }
        assertEquals(2, s.periods.size)
        assertEquals(0L, s.periods[1].expected)
        assertEquals(PeriodStatus.PAID, s.periods[1].status)
        assertEquals(LoanStatus.ACTIVE, s.loan!!.status)
        runSuspend { p.payPrincipal(1, 10) }
        assertEquals(LoanStatus.PAID, s.loan!!.status)
        assertEquals(2, s.periods.size)
    }

    @Test fun `falha no meio reverte a transacao`() {
        val (s, p) = setup()
        val failing = object : LedgerStore by s {
            override suspend fun addPeriod(loanId: Long, draft: PeriodDraft, commitment: CommitmentDraft, status: String): Long = throw IllegalStateException("falha")
        }
        try { runSuspend { PaymentProcessor(failing) { 1L }.payInterest(1, 10_000) }; fail() } catch (e: IllegalStateException) {}
        assertTrue(s.payments.isEmpty())
        assertEquals(0L, s.periods[0].paid)
        assertFalse(s.auditLog.isNotEmpty())
    }
}
