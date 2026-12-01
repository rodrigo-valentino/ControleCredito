package com.controlecredito.feature.loans

import com.controlecredito.core.common.InputParser
import com.controlecredito.domain.finance.InterestTerms
import com.controlecredito.domain.finance.LoanSimulator
import com.controlecredito.domain.finance.LoanValidator
import com.controlecredito.domain.model.InterestChargeModel
import com.controlecredito.domain.model.InterestFrequency
import com.controlecredito.domain.model.InterestType
import com.controlecredito.domain.model.NewLoan
import com.controlecredito.domain.model.ReceiptMode
import com.controlecredito.domain.model.ReceiptTerms

data class LoanForm(
    val personId: Long?,
    val principal: String,
    val type: InterestType,
    val interestValue: String,
    val frequency: InterestFrequency,
    val customDays: String,
    val startDate: String,
    val firstDueDate: String,
    val notes: String,
    val mode: ReceiptMode = ReceiptMode.INTEREST_ONLY,
    val installment: String = "",
    val freeAmount: String = "",
    val chargeModel: InterestChargeModel = InterestChargeModel.PER_PERIOD,
    val installmentCount: String = ""
)

sealed interface ParseResult {
    data class Ok(val loan: NewLoan) : ParseResult
    data class Error(val message: String) : ParseResult
}

object LoanFormParser {
    fun parse(f: LoanForm): ParseResult {
        val personId = f.personId ?: return ParseResult.Error("Selecione um cliente.")
        val principal = InputParser.parseMoneyToCents(f.principal)
            ?: return ParseResult.Error("Valor emprestado inválido.")
        val start = InputParser.parseDate(f.startDate)
            ?: return ParseResult.Error("Data do empréstimo inválida (dd/mm/aaaa).")
        val due = InputParser.parseDate(f.firstDueDate)
            ?: return ParseResult.Error("Primeiro vencimento inválido (dd/mm/aaaa).")

        val parsedInstallments: Int? = if (f.installmentCount.isBlank()) {
            if (f.chargeModel == InterestChargeModel.INITIAL_CAPITAL) {
                return ParseResult.Error("Informe a quantidade de parcelas para juros sobre o capital inicial.")
            } else {
                null
            }
        } else {
            f.installmentCount.trim().toIntOrNull()?.takeIf { it in 1..LoanValidator.MAX_INSTALLMENTS }
                ?: return ParseResult.Error("Quantidade de parcelas inválida (1 a ${LoanValidator.MAX_INSTALLMENTS}).")
        }

        val customDays = if (f.frequency == InterestFrequency.CUSTOM) {
            f.customDays.trim().toIntOrNull()?.takeIf { it > 0 }
                ?: return ParseResult.Error("Informe o período personalizado em dias.")
        } else null

        val terms = try {
            when (f.type) {
                InterestType.FIXED -> InterestTerms(
                    InterestType.FIXED,
                    fixedCents = InputParser.parseMoneyToCents(f.interestValue)
                        ?: return ParseResult.Error("Valor dos juros inválido."),
                    frequency = f.frequency, customDays = customDays
                )
                InterestType.PERCENTAGE -> InterestTerms(
                    InterestType.PERCENTAGE,
                    rateBps = InputParser.parsePercentToBps(f.interestValue)
                        ?: return ParseResult.Error("Taxa de juros inválida."),
                    frequency = f.frequency, customDays = customDays
                )
            }
        } catch (e: IllegalArgumentException) {
            return ParseResult.Error(e.message ?: "Condições de juros inválidas.")
        }

        val receipt = when (f.mode) {
            ReceiptMode.INTEREST_ONLY -> ReceiptTerms()
            ReceiptMode.PRINCIPAL_ONLY, ReceiptMode.INTEREST_AND_PRINCIPAL -> {
                val principalInstallment = if (f.installment.isBlank() && parsedInstallments != null && principal > 0) {
                    LoanSimulator.principalShare(principal, parsedInstallments, 0)
                } else {
                    InputParser.parseMoneyToCents(f.installment)
                        ?: return ParseResult.Error("Valor do principal a receber inválido.")
                }
                ReceiptTerms(f.mode, principalInstallmentCents = principalInstallment)
            }
            ReceiptMode.FREE -> ReceiptTerms(
                f.mode, freeAmountCents = InputParser.parseMoneyToCents(f.freeAmount)
                    ?: return ParseResult.Error("Valor combinado inválido.")
            )
        }
        return ParseResult.Ok(
            NewLoan(
                personId = personId,
                principalCents = principal,
                terms = terms,
                startDate = start,
                firstDueDate = due,
                notes = f.notes.trim().ifBlank { null },
                receipt = receipt,
                chargeModel = f.chargeModel,
                installmentCount = parsedInstallments
            )
        )
    }
}
