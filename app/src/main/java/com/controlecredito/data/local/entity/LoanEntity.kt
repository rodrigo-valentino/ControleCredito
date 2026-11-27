package com.controlecredito.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.controlecredito.domain.model.InterestChargeModel
import com.controlecredito.domain.model.InterestFrequency
import com.controlecredito.domain.model.InterestType

@Entity(
    tableName = "loans",
    indices = [Index("personId")],
    foreignKeys = [ForeignKey(PersonEntity::class, ["id"], ["personId"], onDelete = ForeignKey.RESTRICT)]
)
data class LoanEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val personId: Long,
    val originalPrincipalCents: Long,
    val interestType: InterestType,
    val fixedInterestCents: Long?,
    /** Taxa em basis points. Ex.: 2% = 200. */
    val interestRateBps: Int?,
    val frequency: InterestFrequency,
    val customPeriodDays: Int?,
    val startDate: String,
    val dueDate: String,
    val notes: String?,
    val status: String,
    val createdAt: Long,
    @ColumnInfo(defaultValue = "'PER_PERIOD'") val chargeModel: InterestChargeModel = InterestChargeModel.PER_PERIOD,
    val installmentCount: Int? = null
)
