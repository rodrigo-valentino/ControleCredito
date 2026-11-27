package com.controlecredito.domain.model

import com.controlecredito.domain.finance.InterestTerms
import java.time.LocalDate

/** Dados de um empréstimo a ser criado, com modelo de cobrança e modalidade de recebimento. */
data class NewLoan(
    val personId: Long,
    val principalCents: Long,
    val terms: InterestTerms,
    val startDate: LocalDate,
    val firstDueDate: LocalDate,
    val notes: String? = null,
    val receipt: ReceiptTerms = ReceiptTerms(),
    val chargeModel: InterestChargeModel = InterestChargeModel.PER_PERIOD,
    val installmentCount: Int? = null
)
