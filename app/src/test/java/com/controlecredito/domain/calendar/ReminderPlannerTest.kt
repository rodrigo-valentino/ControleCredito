package com.controlecredito.domain.calendar

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

class ReminderPlannerTest {
    private val zone = ZoneId.of("America/Sao_Paulo")
    private val due = LocalDate.of(2026, 12, 31)
    private val item = DueItem(1, 10, 1, "Ana", DueKind.INTEREST, 10_000, due)
    private fun at(d: LocalDate) = ReminderPlanner.remindAtMillis(d, 0, zone)

    @Test fun `cria lembretes de 30 15 e 7 dias, no proprio dia e de cobranca apos o atraso`() {
        val plan = ReminderPlanner.plan(listOf(item), emptyList(), LocalDate.of(2026, 11, 25), zone)
        assertEquals(listOf(30, 15, 7, 0, -1, -7), plan.toCreate.map { it.daysBefore })
        assertEquals(at(LocalDate.of(2026, 12, 1)), plan.toCreate[0].remindAtMillis)
        assertEquals(at(LocalDate.of(2026, 12, 24)), plan.toCreate[2].remindAtMillis)
        assertEquals(at(LocalDate.of(2026, 12, 31)), plan.toCreate[3].remindAtMillis)   // no dia
        assertEquals(at(LocalDate.of(2027, 1, 1)), plan.toCreate[4].remindAtMillis)     // 1 dia de atraso
        assertEquals(at(LocalDate.of(2027, 1, 7)), plan.toCreate[5].remindAtMillis)     // 7 dias de atraso
    }

    @Test fun `nao cria lembrete cuja data ja passou`() {
        val plan = ReminderPlanner.plan(listOf(item), emptyList(), LocalDate.of(2026, 12, 20), zone) // faltam 11 dias
        assertEquals(listOf(7, 0, -1, -7), plan.toCreate.map { it.daysBefore })
        val hoje = ReminderPlanner.plan(listOf(item), emptyList(), LocalDate.of(2026, 12, 24), zone)
        assertEquals(listOf(7, 0, -1, -7), hoje.toCreate.map { it.daysBefore }) // exatamente hoje ainda vale
        val noDia = ReminderPlanner.plan(listOf(item), emptyList(), LocalDate.of(2026, 12, 31), zone)
        assertEquals(listOf(0, -1, -7), noDia.toCreate.map { it.daysBefore })
    }

    @Test fun `plano e idempotente`() {
        val first = ReminderPlanner.plan(listOf(item), emptyList(), LocalDate.of(2026, 11, 25), zone)
        val existing = first.toCreate.mapIndexed { i, n -> ReminderRecord(i + 1L, n.loanId, n.periodId, n.daysBefore, n.remindAtMillis, true, null) }
        val again = ReminderPlanner.plan(listOf(item), existing, LocalDate.of(2026, 11, 25), zone)
        assertTrue(again.toCreate.isEmpty() && again.toDeactivate.isEmpty() && again.toReactivate.isEmpty())
    }

    @Test fun `periodo quitado cancela lembretes pendentes mas preserva os enviados`() {
        val sent = ReminderRecord(1, 1, 10, 30, ReminderPlanner.remindAtMillis(due, 30, zone), false, 123L)
        val pending = ReminderRecord(2, 1, 10, 15, ReminderPlanner.remindAtMillis(due, 15, zone), true, null)
        val plan = ReminderPlanner.plan(emptyList(), listOf(sent, pending), LocalDate.of(2026, 12, 5), zone)
        assertEquals(listOf(2L), plan.toDeactivate)
    }

    @Test fun `estorno reabre periodo e reativa lembretes cancelados`() {
        val canceled = ReminderRecord(2, 1, 10, 15, ReminderPlanner.remindAtMillis(due, 15, zone), false, null)
        val plan = ReminderPlanner.plan(listOf(item), listOf(canceled), LocalDate.of(2026, 12, 5), zone)
        assertEquals(listOf(2L), plan.toReactivate)
        assertTrue(plan.toCreate.none { it.daysBefore == 15 })
    }

    @Test fun `vencimento remarcado cancela o antigo e cria o novo`() {
        val old = ReminderRecord(1, 1, 10, 7, ReminderPlanner.remindAtMillis(due, 7, zone), true, null)
        val moved = item.copy(dueDate = due.plusMonths(1))
        val plan = ReminderPlanner.plan(listOf(moved), listOf(old), LocalDate.of(2026, 12, 5), zone)
        assertEquals(listOf(1L), plan.toDeactivate)
        assertTrue(plan.toCreate.isNotEmpty())
    }

    @Test fun `dueNow envia somente ativos nao enviados com a hora chegada`() {
        val r7 = ReminderRecord(1, 1, 10, 7, ReminderPlanner.remindAtMillis(due, 7, zone), true, null)
        val r15 = ReminderRecord(2, 1, 10, 15, ReminderPlanner.remindAtMillis(due, 15, zone), true, 5L) // ja enviado
        val r30 = ReminderRecord(3, 1, 10, 30, ReminderPlanner.remindAtMillis(due, 30, zone), false, null) // cancelado
        val before = Instant.ofEpochMilli(r7.remindAtMillis - 1)
        assertTrue(ReminderPlanner.dueNow(listOf(item), listOf(r7, r15, r30), before, zone).isEmpty())
        val now = Instant.ofEpochMilli(r7.remindAtMillis + 60_000)
        val notices = ReminderPlanner.dueNow(listOf(item), listOf(r7, r15, r30), now, zone)
        assertEquals(listOf(1L), notices.map { it.reminderId })
        assertEquals("Vence em 7 dias", notices[0].title)
        assertTrue(notices[0].text.contains("Ana") && notices[0].text.contains("100,00") && notices[0].text.contains("31/12/2026"))
    }

    @Test fun `dueNow ignora vencimento ja passado e item quitado`() {
        val r = ReminderRecord(1, 1, 10, 7, ReminderPlanner.remindAtMillis(due, 7, zone), true, null)
        val late = Instant.ofEpochMilli(ReminderPlanner.remindAtMillis(due.plusDays(2), 0, zone))
        assertTrue(ReminderPlanner.dueNow(listOf(item), listOf(r), late, zone).isEmpty())
        assertTrue(ReminderPlanner.dueNow(emptyList(), listOf(r), Instant.ofEpochMilli(r.remindAtMillis + 1), zone).isEmpty())
    }

    @Test fun `titulos para hoje e amanha`() {
        assertEquals("Vence hoje", ReminderPlanner.message(1, item, 0).title)
        assertEquals("Vence amanhã", ReminderPlanner.message(1, item, 1).title)
        assertTrue(ReminderPlanner.message(1, DueItem(1, 10, 1, "Ana", DueKind.PRINCIPAL, 10_000, due), 3).text.contains("principal"))
    }

    @Test fun `no dia do vencimento e cobranca apos o atraso disparam na data certa`() {
        val r0 = ReminderRecord(1, 1, 10, 0, ReminderPlanner.remindAtMillis(due, 0, zone), true, null)
        val n0 = ReminderPlanner.dueNow(listOf(item), listOf(r0), Instant.ofEpochMilli(r0.remindAtMillis + 1), zone)
        assertEquals("Vence hoje", n0.single().title)

        val r1 = ReminderRecord(2, 1, 10, -1, ReminderPlanner.remindAtMillis(due, -1, zone), true, null)
        val r7 = ReminderRecord(3, 1, 10, -7, ReminderPlanner.remindAtMillis(due, -7, zone), true, null)
        // um dia depois do vencimento: item segue em aberto => cobrança
        val n1 = ReminderPlanner.dueNow(listOf(item), listOf(r1, r7), Instant.ofEpochMilli(r1.remindAtMillis + 1), zone)
        assertEquals(listOf("Venceu ontem"), n1.map { it.title })
        assertTrue(n1.single().text.contains("Ana"))
        val n7 = ReminderPlanner.dueNow(listOf(item), listOf(r7), Instant.ofEpochMilli(r7.remindAtMillis + 1), zone)
        assertEquals("Atrasado há 7 dias", n7.single().title)
        // quitado: some da agenda e não gera cobrança
        assertTrue(ReminderPlanner.dueNow(emptyList(), listOf(r1, r7), Instant.ofEpochMilli(r7.remindAtMillis + 1), zone).isEmpty())
    }
}
