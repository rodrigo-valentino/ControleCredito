package com.controlecredito.data.local.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/** Acordo de recebimento do empréstimo. Renegociar cria um novo e marca o anterior como substituído. */
@Entity(
    tableName = "agreements",
    indices = [Index("loanId")],
    foreignKeys = [ForeignKey(LoanEntity::class, ["id"], ["loanId"], onDelete = ForeignKey.RESTRICT)]
)
data class AgreementEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val loanId: Long,
    val mode: String,                       // ReceiptMode.name
    val principalInstallmentCents: Long?,
    val freeAmountCents: Long?,
    /** Data e posição (índice) a partir dos quais os vencimentos seguintes são calculados. */
    val anchorDueDate: String,
    val anchorIndex: Int,
    val createdAt: Long,
    val supersededAt: Long?
)
