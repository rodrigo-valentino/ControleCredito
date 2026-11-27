package com.controlecredito.domain.finance

import com.controlecredito.domain.model.ReceiptTerms
import java.time.LocalDate

/** Novas condições. Campos nulos mantêm o que já existe. */
data class RenegotiationRequest(
    val receipt: ReceiptTerms,
    val newDueDate: LocalDate? = null,
    val newInterest: InterestTerms? = null,
    val reason: String? = null
)
