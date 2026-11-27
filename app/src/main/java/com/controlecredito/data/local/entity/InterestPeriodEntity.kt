package com.controlecredito.data.local.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "interest_periods",
    indices = [Index("loanId")],
    foreignKeys = [ForeignKey(LoanEntity::class, ["id"], ["loanId"], onDelete = ForeignKey.RESTRICT)]
)
data class InterestPeriodEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val loanId: Long,
    val periodStart: String,
    val periodEnd: String,
    val dueDate: String,
    /** Base usada no cálculo; preservada para não alterar períodos passados. */
    val principalBaseCents: Long,
    val interestExpectedCents: Long,
    val interestPaidCents: Long = 0,
    val status: String,
    val createdAt: Long
)
