package com.controlecredito.data.local.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.controlecredito.domain.model.InterestType

/** Registro imutável: guarda condições anteriores e novas. */
@Entity(
    tableName = "renegotiations",
    indices = [Index("loanId")],
    foreignKeys = [ForeignKey(LoanEntity::class, ["id"], ["loanId"], onDelete = ForeignKey.RESTRICT)]
)
data class RenegotiationEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val loanId: Long,
    val previousDueDate: String,
    val newDueDate: String,
    val previousInterestType: InterestType,
    val previousFixedInterestCents: Long?,
    val previousInterestRateBps: Int?,
    val newInterestType: InterestType,
    val newFixedInterestCents: Long?,
    val newInterestRateBps: Int?,
    val reason: String?,
    val createdAt: Long
)
