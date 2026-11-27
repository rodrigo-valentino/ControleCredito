package com.controlecredito.feature.loans

import com.controlecredito.core.common.InputParser
import com.controlecredito.domain.finance.RenegotiationRequest
import com.controlecredito.domain.model.ReceiptMode
import com.controlecredito.domain.model.ReceiptTerms

data class RenegotiationForm(
    val mode: ReceiptMode,
    val installment: String = "",
    val freeAmount: String = "",
    val newDueDate: String = "",      // vazio = mantém o vencimento atual
    val reason: String = ""
)

sealed interface RenegotiationParse {
    data class Ok(val request: RenegotiationRequest) : RenegotiationParse
    data class Error(val message: String) : RenegotiationParse
}

object RenegotiationFormParser {
    fun parse(f: RenegotiationForm): RenegotiationParse {
        val receipt = when (f.mode) {
            ReceiptMode.INTEREST_ONLY -> ReceiptTerms()
            ReceiptMode.PRINCIPAL_ONLY, ReceiptMode.INTEREST_AND_PRINCIPAL -> ReceiptTerms(
                f.mode, principalInstallmentCents = InputParser.parseMoneyToCents(f.installment)
                    ?: return RenegotiationParse.Error("Valor do principal a receber inválido.")
            )
            ReceiptMode.FREE -> ReceiptTerms(
                f.mode, freeAmountCents = InputParser.parseMoneyToCents(f.freeAmount)
                    ?: return RenegotiationParse.Error("Valor combinado inválido.")
            )
        }
        receipt.validationError()?.let { return RenegotiationParse.Error(it) }
        val due = if (f.newDueDate.isBlank()) null
        else InputParser.parseDate(f.newDueDate) ?: return RenegotiationParse.Error("Novo vencimento inválido (dd/mm/aaaa).")
        return RenegotiationParse.Ok(RenegotiationRequest(receipt, due, null, f.reason.trim().ifBlank { null }))
    }
}
