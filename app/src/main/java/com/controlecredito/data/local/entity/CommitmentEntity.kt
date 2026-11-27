package com.controlecredito.data.local.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index

/**
 * Compromisso de recebimento ligado a um período de juros (1:1). Os JUROS combinados/recebidos
 * ficam em interest_periods; aqui ficam o principal combinado/recebido e a modalidade.
 */
@Entity(
    tableName = "commitments",
    primaryKeys = ["periodId"],
    indices = [Index("loanId"), Index("agreementId")],
    foreignKeys = [
        ForeignKey(InterestPeriodEntity::class, ["id"], ["periodId"], onDelete = ForeignKey.RESTRICT),
        ForeignKey(LoanEntity::class, ["id"], ["loanId"], onDelete = ForeignKey.RESTRICT),
        ForeignKey(AgreementEntity::class, ["id"], ["agreementId"], onDelete = ForeignKey.RESTRICT)
    ]
)
data class CommitmentEntity(
    val periodId: Long,
    val loanId: Long,
    val agreementId: Long,
    val mode: String,                      // ReceiptMode.name
    val calculatedInterestCents: Long,
    val agreedPrincipalCents: Long,
    val expectedPrincipalCents: Long,
    val paidPrincipalCents: Long,
    val createdAt: Long
)
