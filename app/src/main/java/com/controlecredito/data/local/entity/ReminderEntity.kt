package com.controlecredito.data.local.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/** Lembrete de vencimento (30, 15 ou 7 dias antes). Nunca é apagado: vira inativo ou enviado. */
@Entity(
    tableName = "reminders",
    indices = [Index("loanId"), Index("interestPeriodId")],
    foreignKeys = [
        ForeignKey(LoanEntity::class, ["id"], ["loanId"], onDelete = ForeignKey.RESTRICT),
        ForeignKey(InterestPeriodEntity::class, ["id"], ["interestPeriodId"], onDelete = ForeignKey.RESTRICT)
    ]
)
data class ReminderEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val loanId: Long,
    /** Null para vencimento de principal (empréstimo sem período de juros em aberto). */
    val interestPeriodId: Long?,
    val type: String,        // DUE_INTEREST | DUE_PRINCIPAL
    val daysBefore: Int,     // 30, 15 ou 7
    val remindAt: Long,      // epoch millis do momento do aviso
    val active: Boolean = true,
    val sentAt: Long? = null,
    val createdAt: Long
)
