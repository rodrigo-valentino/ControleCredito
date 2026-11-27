package com.controlecredito.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import com.controlecredito.data.local.entity.RenegotiationEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface RenegotiationDao {
    @Query("SELECT * FROM renegotiations WHERE loanId = :loanId ORDER BY createdAt DESC")
    fun observeByLoan(loanId: Long): Flow<List<RenegotiationEntity>>

    @Insert suspend fun insert(item: RenegotiationEntity): Long
}
