package com.controlecredito.domain.calendar

import com.controlecredito.domain.finance.runSuspend
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

class ReminderServiceTest {

    private class FakeStore(var items: List<DueItem>) : ReminderStore {
        val records = mutableListOf<ReminderRecord>()
        private var seq = 0L
        override suspend fun <T> inTransaction(block: suspend () -> T): T = block()
        override suspend fun dueItems() = items
        override suspend fun reminders() = records.toList()
        override suspend fun create(items: List<NewReminder>, createdAtMillis: Long) {
            items.forEach { records += ReminderRecord(++seq, it.loanId, it.periodId, it.daysBefore, it.remindAtMillis, true, null) }
        }
        override suspend fun setActive(ids: List<Long>, active: Boolean) {
            records.replaceAll { if (it.id in ids) it.copy(active = active) else it }
        }
        override suspend fun markSent(reminderId: Long, atMillis: Long) {
            records.replaceAll { if (it.id == reminderId) it.copy(active = false, sentAtMillis = atMillis) else it }
        }
    }

    private val zone: ZoneId = ZoneOffset.UTC
    private val now = Instant.parse("2026-11-25T12:00:00Z")
    private fun item(due: String, loan: Long = 1, period: Long? = 10, cents: Long = 10_000) =
        DueItem(loan, period, 1, "Ana", DueKind.INTEREST, cents, LocalDate.parse(due))

    private class Recorder(var allow: Boolean = true) : ReminderNotifier {
        val shown = mutableListOf<ReminderNotice>()
        override fun show(notice: ReminderNotice): Boolean { if (allow) shown += notice; return allow }
    }

    private fun service(store: ReminderStore, n: ReminderNotifier) = ReminderService(store, n, { now }, { zone })

    @Test fun `cria 30 15 e 7 dias e avisa o que ja chegou`() {
        val store = FakeStore(listOf(item("2026-12-25")))      // vence em 30 dias
        val rec = Recorder()
        assertEquals(1, runSuspend { service(store, rec).run() })
        assertEquals(6, store.records.size)
        assertEquals(listOf(30, 15, 7, 0, -1, -7), store.records.map { it.daysBefore })
        assertEquals("Vence em 30 dias", rec.shown.single().title)
        assertTrue(rec.shown.single().text.contains("Ana"))
        assertTrue(rec.shown.single().text.contains("25/12/2026"))
    }

    @Test fun `rodar de novo nao duplica nem reenvia`() {
        val store = FakeStore(listOf(item("2026-12-25")))
        val rec = Recorder()
        val s = service(store, rec)
        runSuspend { s.run() }
        assertEquals(0, runSuspend { s.run() })
        assertEquals(6, store.records.size)
        assertEquals(1, rec.shown.size)
    }

    @Test fun `sem permissao nao marca como enviado e tenta de novo`() {
        val store = FakeStore(listOf(item("2026-12-25")))
        val rec = Recorder(allow = false)
        assertEquals(0, runSuspend { service(store, rec).run() })
        assertTrue(store.records.all { it.sentAtMillis == null })
        rec.allow = true
        assertEquals(1, runSuspend { service(store, rec).run() })
        assertEquals(1, store.records.count { it.sentAtMillis != null })
    }

    @Test fun `periodo quitado cancela lembretes futuros e nao avisa`() {
        val store = FakeStore(listOf(item("2026-12-25")))
        val rec = Recorder(allow = false)
        runSuspend { service(store, rec).run() }
        store.items = emptyList()                               // pagamento quitou o periodo
        rec.allow = true
        assertEquals(0, runSuspend { service(store, rec).run() })
        assertTrue(store.records.none { it.active })
        assertTrue(rec.shown.isEmpty())
    }

    @Test fun `estorno reabre o periodo e reativa os lembretes`() {
        val store = FakeStore(listOf(item("2026-12-25")))
        val rec = Recorder()
        runSuspend { service(store, rec).run() }
        store.items = emptyList()
        runSuspend { service(store, rec).run() }
        assertFalse(store.records.any { it.active })
        store.items = listOf(item("2026-12-25"))                // estorno
        runSuspend { service(store, rec).run() }
        assertEquals(5, store.records.count { it.active })      // todos voltam, exceto o de 30 dias, já enviado
    }

    @Test fun `principal de emprestimo sem juros tambem gera lembretes`() {
        val principal = DueItem(2, null, 1, "Bruno", DueKind.PRINCIPAL, 50_000, LocalDate.parse("2026-12-10"))
        val store = FakeStore(listOf(principal))                // vence em 15 dias
        val rec = Recorder()
        assertEquals(1, runSuspend { service(store, rec).run() })
        assertEquals("Vence em 15 dias", rec.shown.single().title)
        assertTrue(rec.shown.single().text.contains("principal"))
    }

    // ---- integração com o livro-caixa: quitação, renegociação e cobrança ----
    private class LedgerBacked(val ledger: com.controlecredito.domain.finance.FakeLedgerStore) : ReminderStore {
        val records = mutableListOf<ReminderRecord>()
        private var seq = 0L
        override suspend fun <T> inTransaction(block: suspend () -> T): T = block()
        override suspend fun dueItems() = ledger.dueItems()
        override suspend fun reminders() = records.toList()
        override suspend fun create(items: List<NewReminder>, createdAtMillis: Long) {
            items.forEach { records += ReminderRecord(++seq, it.loanId, it.periodId, it.daysBefore, it.remindAtMillis, true, null) }
        }
        override suspend fun setActive(ids: List<Long>, active: Boolean) { records.replaceAll { if (it.id in ids) it.copy(active = active) else it } }
        override suspend fun markSent(reminderId: Long, atMillis: Long) { records.replaceAll { if (it.id == reminderId) it.copy(active = false, sentAtMillis = atMillis) else it } }
    }

    private fun ledger(firstDue: String): Pair<com.controlecredito.domain.finance.FakeLedgerStore, com.controlecredito.domain.finance.PaymentProcessor> {
        val s = com.controlecredito.domain.finance.FakeLedgerStore().also {
            it.seed(100_000, com.controlecredito.domain.finance.InterestTerms(com.controlecredito.domain.model.InterestType.FIXED, fixedCents = 10_000),
                LocalDate.parse("2026-11-01"), LocalDate.parse(firstDue))
        }
        return s to com.controlecredito.domain.finance.PaymentProcessor(s) { 1L }
    }

    @Test fun `quitar o compromisso cancela os lembretes dele e agenda os do proximo`() {
        val (ledger, proc) = ledger("2026-12-25")
        val store = LedgerBacked(ledger); val rec = Recorder()
        runSuspend { service(store, rec).run() }
        val firstPeriod = ledger.periods[0].id
        runSuspend { proc.payInterest(1, 10_000) }                  // quita: nasce o compromisso de 25/01
        runSuspend { service(store, rec).run() }
        assertTrue(store.records.filter { it.periodId == firstPeriod }.none { it.active })
        val next = store.records.filter { it.periodId == ledger.periods[1].id }
        assertEquals(listOf(30, 15, 7, 0, -1, -7), next.map { it.daysBefore })
        assertTrue(next.all { it.active })
    }

    @Test fun `renegociar reagenda os lembretes para o novo vencimento`() {
        val (ledger, proc) = ledger("2026-12-25")
        val store = LedgerBacked(ledger); val rec = Recorder()
        runSuspend { service(store, rec).run() }                    // 30 dias antes de 25/12 = hoje: enviado
        assertEquals(1, rec.shown.size)
        runSuspend {
            proc.renegotiate(1, com.controlecredito.domain.finance.RenegotiationRequest(
                com.controlecredito.domain.model.ReceiptTerms(), newDueDate = LocalDate.parse("2027-01-20")))
        }
        runSuspend { service(store, rec).run() }
        val active = store.records.filter { it.active }
        assertEquals(listOf(30, 15, 7, 0, -1, -7), active.map { it.daysBefore })
        // todos os ativos são relativos ao novo vencimento (30 dias antes de 20/01 = 21/12)
        val first = Instant.ofEpochMilli(active[0].remindAtMillis).atZone(zone).toLocalDate()
        assertEquals(LocalDate.parse("2026-12-21"), first)
        assertEquals(1, rec.shown.size)                             // nada novo disparou hoje
    }

    @Test fun `cobranca apos o atraso avisa enquanto estiver em aberto`() {
        val (ledger, proc) = ledger("2026-11-24")
        val store = LedgerBacked(ledger); val rec = Recorder()
        var clock = Instant.parse("2026-11-25T12:00:00Z")
        val svc = ReminderService(store, rec, { clock }, { zone })
        assertEquals(1, runSuspend { svc.run() })
        assertEquals("Venceu ontem", rec.shown.last().title)
        clock = Instant.parse("2026-12-01T12:00:00Z")
        assertEquals(1, runSuspend { svc.run() })
        assertEquals("Atrasado há 7 dias", rec.shown.last().title)
        runSuspend { proc.payInterest(1, 10_000) }                  // paga: some a cobrança
        clock = Instant.parse("2026-12-10T12:00:00Z")
        assertEquals(0, runSuspend { svc.run() })
    }
}
