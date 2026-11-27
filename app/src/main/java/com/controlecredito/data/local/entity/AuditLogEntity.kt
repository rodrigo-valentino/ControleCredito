package com.controlecredito.data.local.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/** Histórico não destrutivo de operações. Nunca é editado ou apagado. */
@Entity(
    tableName = "audit_logs",
    indices = [Index("loanId"), Index("personId")],
    foreignKeys = [
        ForeignKey(LoanEntity::class, ["id"], ["loanId"], onDelete = ForeignKey.RESTRICT),
        ForeignKey(PersonEntity::class, ["id"], ["personId"], onDelete = ForeignKey.SET_NULL)
    ]
)
data class AuditLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val loanId: Long?,
    val personId: Long?,
    val entityType: String,
    val entityId: Long,
    val operation: String,   // CREATE | UPDATE | PAYMENT | REVERSAL | RENEGOTIATION...
    val oldValue: String?,
    val newValue: String?,
    val createdAt: Long
)
