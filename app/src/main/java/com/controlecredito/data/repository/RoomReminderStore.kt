package com.controlecredito.data.repository

import androidx.room.withTransaction
import com.controlecredito.core.database.AppDatabase
import com.controlecredito.data.local.dao.CalendarDao
import com.controlecredito.data.local.dao.ReminderDao
import com.controlecredito.data.local.entity.ReminderEntity
import com.controlecredito.domain.calendar.DueItem
import com.controlecredito.domain.calendar.DueKind
import com.controlecredito.domain.calendar.NewReminder
import com.controlecredito.domain.calendar.ReminderRecord
import com.controlecredito.domain.calendar.ReminderStore
import javax.inject.Inject

class RoomReminderStore @Inject constructor(
    private val db: AppDatabase,
    private val calendarDao: CalendarDao,
    private val reminderDao: ReminderDao
) : ReminderStore {

    override suspend fun <T> inTransaction(block: suspend () -> T): T = db.withTransaction { block() }

    override suspend fun dueItems(): List<DueItem> = calendarDao.getOpenDue().toDueItems()

    override suspend fun reminders(): List<ReminderRecord> = reminderDao.getAll().map {
        ReminderRecord(it.id, it.loanId, it.interestPeriodId, it.daysBefore, it.remindAt, it.active, it.sentAt)
    }

    override suspend fun create(items: List<NewReminder>, createdAtMillis: Long) {
        reminderDao.insertAll(
            items.map {
                ReminderEntity(
                    loanId = it.loanId, interestPeriodId = it.periodId,
                    type = if (it.periodId != null) "DUE_INTEREST" else "DUE_PRINCIPAL",
                    daysBefore = it.daysBefore, remindAt = it.remindAtMillis, createdAt = createdAtMillis
                )
            }
        )
    }

    override suspend fun setActive(ids: List<Long>, active: Boolean) = reminderDao.setActive(ids, active)

    override suspend fun markSent(reminderId: Long, atMillis: Long) = reminderDao.markSent(reminderId, atMillis)
}
