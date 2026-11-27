package com.controlecredito.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import com.controlecredito.data.local.entity.AuditLogEntity
import kotlinx.coroutines.flow.Flow

/** Somente inserção e leitura: o histórico é imutável. */
@Dao
interface AuditLogDao {
    @Query("SELECT * FROM audit_logs ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<AuditLogEntity>>

    @Query("SELECT * FROM audit_logs WHERE loanId = :loanId ORDER BY createdAt DESC")
    fun observeByLoan(loanId: Long): Flow<List<AuditLogEntity>>

    @Query("SELECT * FROM audit_logs WHERE entityType = :entityType AND entityId = :entityId ORDER BY createdAt DESC, id DESC")
    suspend fun getByEntity(entityType: String, entityId: Long): List<AuditLogEntity>

    @Insert suspend fun insert(log: AuditLogEntity): Long
}
