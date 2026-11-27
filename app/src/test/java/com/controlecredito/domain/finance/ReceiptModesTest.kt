package com.controlecredito.domain.finance

import com.controlecredito.domain.calendar.DueKind
import com.controlecredito.domain.model.InterestType
import com.controlecredito.domain.model.LoanStatus
import com.controlecredito.domain.model.NewLoan
import com.controlecredito.domain.model.PeriodStatus
import com.controlecredito.domain.model.ReceiptMode
import com.controlecredito.domain.model.ReceiptTerms
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.time.LocalDate

/** Agenda de recebimentos: o que está COMBINADO receber em cada data, por modalidade do acordo. */
class ReceiptModesTest {
    private val fixed100 = InterestTerms(InterestType.FIXED, fixedCents = 10_000)
    private val pct2 = InterestTerms(InterestType.PERCENTAGE, rateBps = 200)
    private val dec1 = LocalDate.of(2026, 12, 1)

    private fun setup(
        original: Long = 100_000, terms: InterestTerms = fixed100, receipt: ReceiptTerms = ReceiptTerms(), firstDue: LocalDate = dec1
    ): Pair<FakeLedgerStore, PaymentProcessor> {
        val s = FakeLedgerStore().also { it.seed(original, terms, LocalDate.of(2026, 11, 1), firstDue, receipt) }
        return s to PaymentProcessor(s) { 1L }
    }
    private fun reject(block: suspend () -> Unit) {
        try { runSuspend(block); fail("deveria rejeitar") } catch (e: PaymentRejectedException) {}
    }
    private val bothMode = ReceiptTerms(ReceiptMode.INTEREST_AND_PRINCIPAL, principalInstallmentCents = 30_000)

    // ---------- somente juros (exemplo do João) ----------
    @Test fun `somente juros mostra R$ 100 e nao soma o principal de R$ 1000`() {
        val (s, _) = setup()
        val item = s.dueItems("João").single()
        assertEquals("João", item.personName)
        assertEquals(10_000L, item.amountCents)
        assertEquals(DueKind.INTEREST, item.kind)
        assertEquals(ReceiptMode.INTEREST_ONLY, item.mode)
        assertEquals(dec1, item.dueDate)
        assertEquals(100_000L, s.principalRemaining())          // continua visível como informação complementar
    }

    @Test fun `somente juros quitado gera o proximo compromisso no mes seguinte`() {
        val (s, p) = setup()
        runSuspend { p.payInterest(1, 10_000) }
        val item = s.dueItems().single()
        assertEquals(LocalDate.of(2027, 1, 1), item.dueDate)
        assertEquals(10_000L, item.amountCents)
        assertEquals(100_000L, s.principalRemaining())
    }

    // ---------- somente principal ----------
    @Test fun `somente principal agenda a parcela e nao cobra juros`() {
        val (s, p) = setup(receipt = ReceiptTerms(ReceiptMode.PRINCIPAL_ONLY, principalInstallmentCents = 30_000))
        val item = s.dueItems().single()
        assertEquals(30_000L, item.amountCents); assertEquals(DueKind.PRINCIPAL, item.kind)
        runSuspend { p.payPrincipal(1, 30_000) }
        assertEquals(LocalDate.of(2027, 1, 1), s.dueItems().single().dueDate)
        assertEquals(70_000L, s.principalRemaining())
        assertTrue(s.periods.all { it.expected == 0L })          // juros não fazem parte deste acordo
        assertEquals(LoanStatus.ACTIVE, s.loan!!.status)
    }

    @Test fun `ultima parcela e limitada ao principal restante e quita o emprestimo`() {
        val (s, p) = setup(receipt = ReceiptTerms(ReceiptMode.PRINCIPAL_ONLY, principalInstallmentCents = 30_000))
        repeat(3) { runSuspend { p.payPrincipal(1, 30_000) } }
        assertEquals(10_000L, s.dueItems().single().amountCents)   // restam R$ 100, não R$ 300
        runSuspend { p.payPrincipal(1, 10_000) }
        assertEquals(LoanStatus.PAID, s.loan!!.status)
        assertTrue(s.dueItems().isEmpty())
    }

    @Test fun `principal pago a mais abate o compromisso e amortiza o excedente`() {
        val (s, p) = setup(receipt = ReceiptTerms(ReceiptMode.PRINCIPAL_ONLY, principalInstallmentCents = 30_000))
        runSuspend { p.payPrincipal(1, 80_000) }
        assertEquals(20_000L, s.principalRemaining())
        assertEquals(20_000L, s.dueItems().single().amountCents)  // próxima parcela limitada ao que resta
        runSuspend { p.payPrincipal(1, 20_000) }
        assertEquals(LoanStatus.PAID, s.loan!!.status)
    }

    // ---------- juros + principal ----------
    @Test fun `juros mais principal mostra os dois componentes e a soma`() {
        val (s, _) = setup(receipt = bothMode)
        val item = s.dueItems().single()
        assertEquals(10_000L, item.interestCents); assertEquals(30_000L, item.principalCents)
        assertEquals(40_000L, item.amountCents); assertEquals(DueKind.BOTH, item.kind)
    }

    @Test fun `receber o compromisso quita, amortiza e recalcula os juros percentuais`() {
        val (s, p) = setup(original = 200_000, terms = pct2, receipt = bothMode)
        assertEquals(4_000L + 30_000L, s.dueItems().single().amountCents)
        runSuspend { p.receive(1, 34_000) }
        assertEquals(PeriodStatus.PAID, s.periods[0].status)
        assertEquals(170_000L, s.principalRemaining())
        val next = s.dueItems().single()
        assertEquals(3_400L, next.interestCents)                  // 2% do principal vigente (R$ 1.700)
        assertEquals(30_000L, next.principalCents)
        assertEquals(LocalDate.of(2027, 1, 1), next.dueDate)
    }

    @Test fun `pagamento parcial mostra somente o saldo pendente do compromisso`() {
        val (s, p) = setup(receipt = bothMode)
        runSuspend { p.receive(1, 15_000) }                       // juros 100 primeiro, depois 50 de principal
        assertEquals(PeriodStatus.PARTIAL, s.periods[0].status)
        val item = s.dueItems().single()
        assertEquals(0L, item.interestCents); assertEquals(25_000L, item.principalCents)
        assertEquals(1, s.periods.size)                           // não gera novo compromisso antes de quitar
        runSuspend { p.receive(1, 25_000) }
        assertEquals(2, s.periods.size)
        assertEquals(40_000L, s.dueItems().single().amountCents)
    }

    @Test fun `pagar so os juros mantem o principal combinado pendente`() {
        val (s, p) = setup(receipt = bothMode)
        runSuspend { p.payInterest(1, 10_000) }
        assertEquals(PeriodStatus.PARTIAL, s.periods[0].status)
        assertEquals(30_000L, s.dueItems().single().amountCents)
        runSuspend { p.payPrincipal(1, 30_000) }
        assertEquals(PeriodStatus.PAID, s.periods[0].status)
        assertEquals(2, s.periods.size)
    }

    @Test fun `principal avulso acima do combinado credita o combinado e amortiza o resto sem duplicar`() {
        val (s, p) = setup(receipt = bothMode)
        runSuspend { p.payPrincipal(1, 50_000) }
        assertEquals(50_000L, s.principalRemaining())
        assertEquals(10_000L, s.dueItems().single().amountCents)  // só restam os juros combinados
        val allocs = s.payments.single().allocs
        assertEquals(2, allocs.size)
        assertEquals(50_000L, allocs.sumOf { it.amountCents })     // integridade: soma = pagamento
    }

    @Test fun `receber acima do previsto ou sem compromisso e rejeitado`() {
        val (_, p) = setup(receipt = bothMode)
        reject { p.receive(1, 40_001) }
        reject { p.receive(1, 0) }
        val (_, p0) = setup(terms = InterestTerms(InterestType.FIXED, fixedCents = 0))
        reject { p0.receive(1, 100) }
    }

    // ---------- livre negociação ----------
    @Test fun `livre negociacao divide o valor combinado entre juros e principal`() {
        val (s, p) = setup(receipt = ReceiptTerms(ReceiptMode.FREE, freeAmountCents = 25_000))
        val item = s.dueItems().single()
        assertEquals(ReceiptMode.FREE, item.mode)
        assertEquals(10_000L, item.interestCents); assertEquals(15_000L, item.principalCents)
        runSuspend { p.receive(1, 25_000) }
        assertEquals(85_000L, s.principalRemaining())
        assertEquals(25_000L, s.dueItems().single().amountCents)
    }

    @Test fun `livre negociacao menor que os juros combina apenas parte dos juros`() {
        val (s, _) = setup(receipt = ReceiptTerms(ReceiptMode.FREE, freeAmountCents = 6_000))
        val item = s.dueItems().single()
        assertEquals(6_000L, item.interestCents); assertEquals(0L, item.principalCents)
        assertEquals(10_000L, s.periods[0].calc)                  // juros calculados ficam registrados
    }

    // ---------- estorno ----------
    @Test fun `estornar recebimento restaura o compromisso e cancela o proximo`() {
        val (s, p) = setup(receipt = bothMode)
        runSuspend { p.receive(1, 40_000) }
        runSuspend { p.reverseLastPayment(1) }
        assertEquals(PeriodStatus.PENDING, s.periods[0].status)
        assertEquals(0L, s.periods[0].paidPrin)
        assertEquals(PeriodStatus.CANCELED, s.periods[1].status)
        assertEquals(40_000L, s.dueItems().single().amountCents)
        assertEquals(dec1, s.loan!!.dueDate)
        assertEquals(100_000L, s.principalRemaining())
        runSuspend { p.receive(1, 15_000) }
        runSuspend { p.reverseLastPayment(1) }
        assertEquals(40_000L, s.dueItems().single().amountCents)
    }

    // ---------- renegociação ----------
    @Test fun `renegociar atualiza o compromisso em aberto e os seguintes sem apagar o historico`() {
        val (s, p) = setup()
        val before = s.periods[0].id
        runSuspend {
            p.renegotiate(1, RenegotiationRequest(
                ReceiptTerms(ReceiptMode.INTEREST_AND_PRINCIPAL, principalInstallmentCents = 20_000),
                newDueDate = LocalDate.of(2026, 12, 10),
                newInterest = InterestTerms(InterestType.FIXED, fixedCents = 5_000),
                reason = "acordo verbal"
            ))
        }
        assertEquals(before, s.periods[0].id)                      // mesmo registro: histórico preservado
        val item = s.dueItems().single()
        assertEquals(5_000L, item.interestCents); assertEquals(20_000L, item.principalCents)
        assertEquals(LocalDate.of(2026, 12, 10), item.dueDate)
        assertEquals(LocalDate.of(2026, 12, 10), s.loan!!.dueDate)
        assertEquals(5_000L, s.loan!!.terms.fixedCents)
        assertEquals(1, s.renegotiations.size)
        assertEquals(LocalDate.of(2026, 12, 1), s.renegotiations[0].prevDue)
        assertEquals(2, s.agreements.size); assertNotNull(s.agreements[0].supersededAt)
        val ren = s.auditLog.first { it.op == "RENEGOTIATION" }
        assertTrue(ren.old!!.contains("\"receiptMode\":\"INTEREST_ONLY\"") && ren.new!!.contains("\"receiptMode\":\"INTEREST_AND_PRINCIPAL\""))
        // compromissos futuros seguem o novo vencimento (10/12 + 1 mês) e o novo acordo
        runSuspend { p.receive(1, 25_000) }
        val next = s.dueItems().single()
        assertEquals(LocalDate.of(2027, 1, 10), next.dueDate)
        assertEquals(25_000L, next.amountCents)
    }

    @Test fun `renegociar nunca fica abaixo do que ja foi recebido`() {
        val (s, p) = setup()
        runSuspend { p.payInterest(1, 6_000) }                    // parcial
        runSuspend { p.renegotiate(1, RenegotiationRequest(ReceiptTerms(), newInterest = InterestTerms(InterestType.FIXED, fixedCents = 4_000))) }
        assertEquals(6_000L, s.periods[0].expected)               // mantém o já recebido
        assertEquals(PeriodStatus.PAID, s.periods[0].status)
        assertEquals(4_000L, s.periods[1].expected)               // próximo já usa os novos juros
        assertEquals(LocalDate.of(2027, 1, 1), s.loan!!.dueDate)
    }

    @Test fun `renegociar emprestimo sem compromisso cria um na data informada`() {
        val (s, p) = setup(terms = InterestTerms(InterestType.FIXED, fixedCents = 0))
        assertTrue(s.dueItems().isEmpty())
        reject { p.renegotiate(1, RenegotiationRequest(ReceiptTerms(ReceiptMode.PRINCIPAL_ONLY, principalInstallmentCents = 40_000))) }
        runSuspend { p.renegotiate(1, RenegotiationRequest(ReceiptTerms(ReceiptMode.PRINCIPAL_ONLY, principalInstallmentCents = 40_000), newDueDate = LocalDate.of(2027, 2, 15))) }
        val item = s.dueItems().single()
        assertEquals(40_000L, item.amountCents); assertEquals(LocalDate.of(2027, 2, 15), item.dueDate)
        runSuspend { p.payPrincipal(1, 40_000) }
        assertEquals(LocalDate.of(2027, 3, 15), s.dueItems().single().dueDate)
    }

    @Test fun `renegociacao invalida e rejeitada`() {
        val (s, p) = setup()
        reject { p.renegotiate(1, RenegotiationRequest(ReceiptTerms(ReceiptMode.PRINCIPAL_ONLY))) }
        reject { p.renegotiate(1, RenegotiationRequest(ReceiptTerms(), newDueDate = LocalDate.of(2026, 10, 1))) }
        assertTrue(s.renegotiations.isEmpty())
        val (s2, p2) = setup()
        runSuspend { p2.payPrincipal(1, 100_000) }; runSuspend { p2.payInterest(1, 10_000) }
        assertEquals(LoanStatus.PAID, s2.loan!!.status)
        reject { p2.renegotiate(1, RenegotiationRequest(ReceiptTerms())) }
    }

    @Test fun `estornar apos renegociar funciona e o acordo novo permanece`() {
        val (s, p) = setup()
        runSuspend { p.renegotiate(1, RenegotiationRequest(bothMode, newDueDate = LocalDate.of(2026, 12, 10))) }
        runSuspend { p.receive(1, 40_000) }
        runSuspend { p.reverseLastPayment(1) }
        assertEquals(40_000L, s.dueItems().single().amountCents)
        assertEquals(1, s.renegotiations.size)
    }

    // ---------- criação / validação ----------
    @Test fun `criar emprestimo grava acordo, compromisso e auditoria da modalidade`() {
        val s = FakeLedgerStore()
        runSuspend { LoanCreator(s) { 1L }.create(NewLoan(1, 100_000, fixed100, LocalDate.of(2026, 11, 1), dec1, null, bothMode)) }
        assertEquals(1, s.agreements.size)
        assertEquals(ReceiptMode.INTEREST_AND_PRINCIPAL, s.periods.single().mode)
        val a = s.auditLog.single()
        assertEquals("LOAN_CREATE", a.op)
        assertTrue(a.new!!.contains("\"receiptMode\":\"INTEREST_AND_PRINCIPAL\"") && a.new!!.contains("\"firstReceiptCents\":40000"))
    }

    @Test fun `modalidade sem valor e invalida`() {
        fun loan(r: ReceiptTerms) = NewLoan(1, 100_000, fixed100, LocalDate.of(2026, 11, 1), dec1, null, r)
        assertFalse(LoanValidator.validate(loan(ReceiptTerms())) != null)
        assertNotNull(LoanValidator.validate(loan(ReceiptTerms(ReceiptMode.PRINCIPAL_ONLY))))
        assertNotNull(LoanValidator.validate(loan(ReceiptTerms(ReceiptMode.INTEREST_AND_PRINCIPAL, principalInstallmentCents = 0))))
        assertNotNull(LoanValidator.validate(loan(ReceiptTerms(ReceiptMode.FREE))))
        assertFalse(LoanValidator.validate(loan(ReceiptTerms(ReceiptMode.FREE, freeAmountCents = 5_000))) != null)
    }

    @Test fun `falha no meio de um recebimento reverte tudo`() {
        val (s, p) = setup(receipt = bothMode)
        val failing = object : LedgerStore by s {
            override suspend fun addPeriod(loanId: Long, draft: PeriodDraft, commitment: CommitmentDraft, status: String): Long =
                throw IllegalStateException("falha")
        }
        try { runSuspend { PaymentProcessor(failing) { 1L }.receive(1, 40_000) }; fail() } catch (e: IllegalStateException) {}
        assertTrue(s.payments.isEmpty())
        assertEquals(0L, s.periods[0].paid); assertEquals(0L, s.periods[0].paidPrin)
        assertEquals(40_000L, s.dueItems().single().amountCents)
    }
}
