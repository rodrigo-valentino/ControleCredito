package com.controlecredito.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import com.controlecredito.data.local.entity.ReminderEntity

@Dao
interface ReminderDao {
    @Query("SELECT * FROM reminders")
    suspend fun getAll(): List<ReminderEntity>

    @Query("SELECT * FROM reminders WHERE loanId = :loanId")
    suspend fun getByLoan(loanId: Long): List<ReminderEntity>

    @Insert suspend fun insertAll(items: List<ReminderEntity>)

    @Query("UPDATE reminders SET active = :active WHERE id IN (:ids)")
    suspend fun setActive(ids: List<Long>, active: Boolean)

    @Query("UPDATE reminders SET sentAt = :at, active = 0 WHERE id = :id")
    suspend fun markSent(id: Long, at: Long)
}
