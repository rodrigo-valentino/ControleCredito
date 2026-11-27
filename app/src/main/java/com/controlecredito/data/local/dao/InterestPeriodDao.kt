package com.controlecredito.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import com.controlecredito.data.local.entity.InterestPeriodEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface InterestPeriodDao {
    @Query("SELECT * FROM interest_periods WHERE loanId = :loanId ORDER BY dueDate")
    fun observeByLoan(loanId: Long): Flow<List<InterestPeriodEntity>>

    @Query("SELECT * FROM interest_periods WHERE loanId = :loanId ORDER BY id")
    suspend fun getByLoan(loanId: Long): List<InterestPeriodEntity>

    @Query("SELECT * FROM interest_periods WHERE loanId = :loanId ORDER BY dueDate DESC LIMIT 1")
    suspend fun getLatest(loanId: Long): InterestPeriodEntity?

    @Query("SELECT COUNT(*) FROM interest_periods WHERE loanId = :loanId")
    suspend fun countByLoan(loanId: Long): Int

    @Query("UPDATE interest_periods SET interestPaidCents = :paid, status = :status WHERE id = :id")
    suspend fun updatePaid(id: Long, paid: Long, status: String)

    @Query("UPDATE interest_periods SET interestPaidCents = :paid, interestExpectedCents = :expected, status = :status WHERE id = :id")
    suspend fun updateAmounts(id: Long, paid: Long, expected: Long, status: String)

    @Query("UPDATE interest_periods SET dueDate = :dueDate, periodEnd = :dueDate WHERE id = :id")
    suspend fun setDueDate(id: Long, dueDate: String)

    @Query("UPDATE interest_periods SET status = :status WHERE id = :id")
    suspend fun setStatus(id: Long, status: String)

    @Insert suspend fun insert(period: InterestPeriodEntity): Long
    @Update suspend fun update(period: InterestPeriodEntity)
}
