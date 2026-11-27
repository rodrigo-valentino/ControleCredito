package com.controlecredito.domain.finance

import com.controlecredito.domain.model.InterestChargeModel
import com.controlecredito.domain.model.NewLoan
import com.controlecredito.domain.model.Person

object LoanValidator {
    /** Limite de segurança para valores monetários: R$ 1 trilhão, em centavos. */
    const val MAX_CENTS = 100_000_000_000_000L
    const val MAX_INSTALLMENTS = 360
    const val INACTIVE_PERSON_MESSAGE = "Cliente inativo não pode receber novos empréstimos."

    /** Retorna a mensagem de erro, ou null se o empréstimo for válido. Juros de R$ 0,00 são permitidos. */
    fun validate(loan: NewLoan, isPersonActive: Boolean = true): String? = when {
        !isPersonActive -> INACTIVE_PERSON_MESSAGE
        loan.principalCents <= 0 -> "O valor emprestado deve ser maior que zero."
        loan.principalCents > MAX_CENTS -> "O valor emprestado excede o limite permitido."
        (loan.terms.fixedCents ?: 0) > MAX_CENTS -> "O valor dos juros excede o limite permitido."
        loan.chargeModel == InterestChargeModel.INITIAL_CAPITAL && (loan.installmentCount == null || loan.installmentCount <= 0) ->
            "Informe a quantidade de parcelas para juros sobre o capital inicial."
        loan.installmentCount != null && (loan.installmentCount <= 0 || loan.installmentCount > MAX_INSTALLMENTS) ->
            "A quantidade de parcelas deve estar entre 1 e $MAX_INSTALLMENTS."
        interestOverflows(loan) -> "Os juros calculados excedem o limite suportado."
        loan.receipt.validationError() != null -> loan.receipt.validationError()
        loan.firstDueDate.isBefore(loan.startDate) ->
            "O primeiro vencimento não pode ser anterior à data do empréstimo."
        else -> null
    }

    fun validate(loan: NewLoan, person: Person?): String? = when {
        person == null -> "Cliente não encontrado."
        else -> validate(loan, isPersonActive = person.isActive)
    }

    private fun interestOverflows(loan: NewLoan): Boolean = try {
        InterestCalculator.expected(loan.terms, loan.principalCents); false
    } catch (e: IllegalArgumentException) { true }
}
