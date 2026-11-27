package com.controlecredito.domain.calendar

import java.time.Instant
import java.time.ZoneId
import javax.inject.Inject

interface ReminderStore {
    suspend fun <T> inTransaction(block: suspend () -> T): T
    /** Vencimentos em aberto, lidos do banco. */
    suspend fun dueItems(): List<DueItem>
    suspend fun reminders(): List<ReminderRecord>
    suspend fun create(items: List<NewReminder>, createdAtMillis: Long)
    suspend fun setActive(ids: List<Long>, active: Boolean)
    suspend fun markSent(reminderId: Long, atMillis: Long)
}

/** Exibe a notificação. Retorna false se não foi possível (ex.: permissão negada); nesse caso tenta de novo depois. */
fun interface ReminderNotifier {
    fun show(notice: ReminderNotice): Boolean
}

/** Sincroniza os lembretes com os vencimentos reais e dispara os que chegaram na hora. */
class ReminderService(
    private val store: ReminderStore,
    private val notifier: ReminderNotifier,
    private val clock: () -> Instant,
    private val zone: () -> ZoneId
) {
    @Inject constructor(store: ReminderStore, notifier: ReminderNotifier) :
        this(store, notifier, { Instant.now() }, { ZoneId.systemDefault() })

    /** @return quantidade de notificações exibidas. */
    suspend fun run(): Int {
        val now = clock()
        val z = zone()
        val today = now.atZone(z).toLocalDate()
        val items = store.dueItems()

        store.inTransaction {
            val plan = ReminderPlanner.plan(items, store.reminders(), today, z)
            if (plan.toCreate.isNotEmpty()) store.create(plan.toCreate, now.toEpochMilli())
            if (plan.toDeactivate.isNotEmpty()) store.setActive(plan.toDeactivate, false)
            if (plan.toReactivate.isNotEmpty()) store.setActive(plan.toReactivate, true)
        }

        var shown = 0
        for (notice in ReminderPlanner.dueNow(items, store.reminders(), now, z)) {
            if (notifier.show(notice)) {
                store.markSent(notice.reminderId, now.toEpochMilli())
                shown++
            }
        }
        return shown
    }
}
