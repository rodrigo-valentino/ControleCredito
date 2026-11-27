package com.controlecredito.domain.calendar

import com.controlecredito.core.common.formatBrl
import com.controlecredito.core.common.InputParser
import com.controlecredito.domain.model.ReceiptMode
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

data class ReminderRecord(
    val id: Long,
    val loanId: Long,
    val periodId: Long?,
    val daysBefore: Int,
    val remindAtMillis: Long,
    val active: Boolean,
    val sentAtMillis: Long?
)

data class NewReminder(val loanId: Long, val periodId: Long?, val daysBefore: Int, val remindAtMillis: Long)

data class ReminderPlan(
    val toCreate: List<NewReminder>,
    val toDeactivate: List<Long>,
    val toReactivate: List<Long>
)

data class ReminderNotice(val reminderId: Long, val title: String, val text: String)

/** Regras dos lembretes de 30, 15 e 7 dias. Puro e sem Android: o Worker só executa o plano. */
object ReminderPlanner {
    /** Dias antes do vencimento (30, 15, 7), no próprio dia (0) e cobrança após o atraso (-1, -7). */
    val OFFSETS = listOf(30, 15, 7, 0, -1, -7)
    const val HOUR_OF_DAY = 9

    private data class Key(val loanId: Long, val periodId: Long?, val remindAt: Long)

    fun remindAtMillis(due: LocalDate, daysBefore: Int, zone: ZoneId): Long =
        due.minusDays(daysBefore.toLong()).atTime(HOUR_OF_DAY, 0).atZone(zone).toInstant().toEpochMilli()

    /**
     * Compara vencimentos em aberto com os lembretes existentes:
     * cria os que faltam (somente datas de hoje em diante), cancela os de períodos
     * quitados/cancelados/remarcados e reativa os cancelados cujo período reabriu (estorno).
     */
    fun plan(items: List<DueItem>, existing: List<ReminderRecord>, today: LocalDate, zone: ZoneId): ReminderPlan {
        val wanted = HashSet<Key>()
        val toCreate = mutableListOf<NewReminder>()
        val byKey = existing.associateBy { Key(it.loanId, it.periodId, it.remindAtMillis) }
        val toReactivate = mutableListOf<Long>()

        for (item in items) for (days in OFFSETS) {
            if (item.dueDate.minusDays(days.toLong()).isBefore(today)) continue
            val at = remindAtMillis(item.dueDate, days, zone)
            val key = Key(item.loanId, item.periodId, at)
            wanted += key
            val found = byKey[key]
            when {
                found == null -> toCreate += NewReminder(item.loanId, item.periodId, days, at)
                !found.active && found.sentAtMillis == null -> toReactivate += found.id
            }
        }
        val toDeactivate = existing.filter { it.active && it.sentAtMillis == null && Key(it.loanId, it.periodId, it.remindAtMillis) !in wanted }
            .map { it.id }
        return ReminderPlan(toCreate, toDeactivate, toReactivate)
    }

    /** Lembretes ativos, ainda não enviados, cuja hora chegou e cujo vencimento não passou. */
    fun dueNow(items: List<DueItem>, existing: List<ReminderRecord>, now: Instant, zone: ZoneId): List<ReminderNotice> {
        val today = now.atZone(zone).toLocalDate()
        val byKey = items.associateBy { Triple(it.loanId, it.periodId, it.dueDate) }
        return existing.filter { it.active && it.sentAtMillis == null && it.remindAtMillis <= now.toEpochMilli() }
            .mapNotNull { r ->
                val due = Instant.ofEpochMilli(r.remindAtMillis).atZone(zone).toLocalDate().plusDays(r.daysBefore.toLong())
                val item = byKey[Triple(r.loanId, r.periodId, due)] ?: return@mapNotNull null
                // avisos de antecedência não valem após o vencimento; os de cobrança (daysBefore < 0) valem
                if (r.daysBefore >= 0 && item.dueDate.isBefore(today)) return@mapNotNull null
                message(r.id, item, ChronoUnit.DAYS.between(today, item.dueDate).toInt())
            }
    }

    fun message(reminderId: Long, item: DueItem, daysUntil: Int): ReminderNotice {
        val title = when {
            daysUntil > 1 -> "Vence em $daysUntil dias"
            daysUntil == 1 -> "Vence amanhã"
            daysUntil == 0 -> "Vence hoje"
            daysUntil == -1 -> "Venceu ontem"
            else -> "Atrasado há ${-daysUntil} dias"
        }
        val what = when (item.mode) {
            ReceiptMode.INTEREST_ONLY -> "juros"
            ReceiptMode.PRINCIPAL_ONLY -> "principal"
            ReceiptMode.INTEREST_AND_PRINCIPAL -> "juros + principal"
            ReceiptMode.FREE -> "valor combinado"
        }
        return ReminderNotice(
            reminderId, title,
            "${item.personName} — ${item.amountCents.formatBrl()} de $what • ${InputParser.formatDate(item.dueDate)}"
        )
    }
}
