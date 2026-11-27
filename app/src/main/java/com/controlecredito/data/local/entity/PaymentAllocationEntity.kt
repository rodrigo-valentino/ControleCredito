package com.controlecredito.data.local.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "payment_allocations",
    indices = [Index("paymentId"), Index("interestPeriodId")],
    foreignKeys = [
        ForeignKey(PaymentEntity::class, ["id"], ["paymentId"], onDelete = ForeignKey.RESTRICT),
        ForeignKey(InterestPeriodEntity::class, ["id"], ["interestPeriodId"], onDelete = ForeignKey.RESTRICT)
    ]
)
data class PaymentAllocationEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val paymentId: Long,
    val interestPeriodId: Long?,
    val allocationType: String, // INTEREST | PRINCIPAL
    val amountCents: Long
)
