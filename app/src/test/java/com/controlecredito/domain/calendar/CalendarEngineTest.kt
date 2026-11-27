package com.controlecredito.domain.calendar

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth

class CalendarEngineTest {
    private fun item(loan: Long, name: String, cents: Long, d: String, kind: DueKind = DueKind.INTEREST) =
        DueItem(loan, loan * 10, 1, name, kind, cents, LocalDate.parse(d))

    private val items = listOf(
        item(1, "Bruno", 10_000, "2026-12-01"),
        item(2, "Ana", 4_000, "2026-12-01"),     // mesmo dia, outro emprestimo
        item(3, "Ana", 2_000, "2026-12-01"),     // mesma pessoa, mesma data, outro emprestimo
        item(4, "Carla", 5_000, "2026-12-09"),
        item(5, "Duda", 7_000, "2027-01-02"),
        item(6, "Eva", 9_000, "2026-11-20")
    )

    @Test fun `dia mostra operacoes separadas ordenadas por nome`() {
        val d = CalendarEngine.forDay(items, LocalDate.of(2026, 12, 1))
        assertEquals(listOf("Ana", "Ana", "Bruno"), d.map { it.personName })
        assertEquals(listOf(2L, 3L, 1L), d.map { it.loanId })
        assertEquals(16_000L, CalendarEngine.totalCents(d))
    }

    @Test fun `semana comeca no domingo e traz 7 dias`() {
        val w = CalendarEngine.forWeek(items, LocalDate.of(2026, 12, 3)) // quinta
        assertEquals(LocalDate.of(2026, 11, 29), w.keys.first())
        assertEquals(LocalDate.of(2026, 12, 5), w.keys.last())
        assertEquals(7, w.size)
        assertEquals(3, w[LocalDate.of(2026, 12, 1)]!!.size)
        assertTrue(w[LocalDate.of(2026, 12, 2)]!!.isEmpty())
        val seg = CalendarEngine.weekRange(LocalDate.of(2026, 12, 3), DayOfWeek.MONDAY)
        assertEquals(LocalDate.of(2026, 11, 30), seg.start)
        assertTrue(LocalDate.of(2026, 12, 6) in seg)
    }

    @Test fun `mes agrupa apenas dias com vencimentos e ignora outros meses`() {
        val m = CalendarEngine.forMonth(items, YearMonth.of(2026, 12))
        assertEquals(listOf(LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 9)), m.keys.toList())
        assertEquals(4, m.values.sumOf { it.size })
    }

    @Test fun `lista cronologica`() {
        val l = CalendarEngine.chronological(items)
        assertEquals("Eva", l.first().personName)
        assertEquals("Duda", l.last().personName)
        assertEquals(l.map { it.dueDate }, l.map { it.dueDate }.sorted())
    }

    @Test fun `grade do mes`() {
        val g = CalendarEngine.monthGrid(YearMonth.of(2026, 12)) // 1/12/2026 e terca
        assertTrue(g.all { it.size == 7 })
        assertEquals(listOf(null, null, LocalDate.of(2026, 12, 1)), g[0].take(3))
        assertEquals(LocalDate.of(2026, 12, 31), g.last().filterNotNull().last())
        assertEquals(31, g.flatten().filterNotNull().size)
        val fev = CalendarEngine.monthGrid(YearMonth.of(2028, 2)) // bissexto
        assertEquals(29, fev.flatten().filterNotNull().size)
        val fev2 = CalendarEngine.monthGrid(YearMonth.of(2027, 2), DayOfWeek.MONDAY) // 1/2/2027 = segunda
        assertEquals(LocalDate.of(2027, 2, 1), fev2[0][0])
        assertEquals(4, fev2.size)
    }

    @Test fun `situacao do vencimento`() {
        val today = LocalDate.of(2026, 12, 1)
        assertEquals(DueStatus.OVERDUE, items[5].status(today))
        assertEquals(DueStatus.TODAY, items[0].status(today))
        assertEquals(DueStatus.UPCOMING, items[3].status(today))
    }

    // ---- agenda de recebimentos gerada pelo motor (modalidades diferentes no mesmo dia) ----
    private fun agenda(): List<DueItem> {
        fun ledger(original: Long, receipt: com.controlecredito.domain.model.ReceiptTerms, due: String): com.controlecredito.domain.finance.FakeLedgerStore =
            com.controlecredito.domain.finance.FakeLedgerStore().also {
                it.seed(original, com.controlecredito.domain.finance.InterestTerms(com.controlecredito.domain.model.InterestType.FIXED, fixedCents = 10_000),
                    LocalDate.parse("2026-11-01"), LocalDate.parse(due), receipt)
            }
        val somenteJuros = ledger(100_000, com.controlecredito.domain.model.ReceiptTerms(), "2026-12-01").dueItems("João")
        val ambos = ledger(50_000, com.controlecredito.domain.model.ReceiptTerms(com.controlecredito.domain.model.ReceiptMode.INTEREST_AND_PRINCIPAL, principalInstallmentCents = 20_000), "2026-12-01").dueItems("João")
        val livre = ledger(80_000, com.controlecredito.domain.model.ReceiptTerms(com.controlecredito.domain.model.ReceiptMode.FREE, freeAmountCents = 25_000), "2026-12-03").dueItems("Maria")
        return somenteJuros + ambos + livre
    }

    @Test fun `mesma pessoa com dois emprestimos no mesmo dia aparece separada com seus valores`() {
        val day = CalendarEngine.forDay(agenda(), LocalDate.of(2026, 12, 1))
        assertEquals(2, day.size)
        assertEquals(listOf("João", "João"), day.map { it.personName })
        assertEquals(setOf(10_000L, 30_000L), day.map { it.amountCents }.toSet())      // R$ 100 (juros) e R$ 300 (juros + principal)
        assertEquals(setOf(com.controlecredito.domain.model.ReceiptMode.INTEREST_ONLY, com.controlecredito.domain.model.ReceiptMode.INTEREST_AND_PRINCIPAL), day.map { it.mode }.toSet())
    }

    @Test fun `agenda por semana mes e lista mostra so o combinado, sem somar o principal das dividas`() {
        val items = agenda()
        val week = CalendarEngine.forWeek(items, LocalDate.of(2026, 12, 2))             // domingo 29/11 a sábado 05/12
        assertEquals(7, week.size)
        assertEquals(2, week[LocalDate.of(2026, 12, 1)]!!.size)
        assertEquals(listOf("Maria"), week[LocalDate.of(2026, 12, 3)]!!.map { it.personName })
        val month = CalendarEngine.forMonth(items, java.time.YearMonth.of(2026, 12))
        assertEquals(listOf(LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 3)), month.keys.toList())
        val list = CalendarEngine.chronological(items)
        assertEquals(3, list.size)
        assertEquals(10_000L + 30_000L + 25_000L, list.sumOf { it.amountCents })       // nada do principal total (R$ 2.300)
        assertTrue(CalendarEngine.forMonth(items, java.time.YearMonth.of(2027, 1)).isEmpty())
    }
}
