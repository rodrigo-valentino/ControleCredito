package com.controlecredito.domain.finance

import com.controlecredito.domain.model.AllocationType

data class Allocation(val type: String, val amountCents: Long)

class PaymentRejectedException(message: String) : IllegalArgumentException(message)

object PaymentAllocator {

    /** Pagamento somente de juros: nunca reduz o principal. */
    fun interestOnly(amountCents: Long, pendingInterestCents: Long): List<Allocation> {
        validate(amountCents)
        if (amountCents > pendingInterestCents)
            throw PaymentRejectedException("Valor maior que os juros pendentes")
        return listOf(Allocation(AllocationType.INTEREST, amountCents))
    }

    /** Pagamento de principal: reduz o saldo principal. */
    fun principalOnly(amountCents: Long, principalRemainingCents: Long): List<Allocation> {
        validate(amountCents)
        if (amountCents > principalRemainingCents)
            throw PaymentRejectedException("Valor maior que o principal restante")
        return listOf(Allocation(AllocationType.PRINCIPAL, amountCents))
    }

    fun newPrincipal(principalCents: Long, allocations: List<Allocation>): Long =
        principalCents - allocations.filter { it.type == AllocationType.PRINCIPAL }.sumOf { it.amountCents }

    /** Regra de integridade: soma das alocações = valor do pagamento. */
    fun isBalanced(totalCents: Long, allocations: List<Allocation>): Boolean =
        allocations.sumOf { it.amountCents } == totalCents

    private fun validate(amountCents: Long) {
        if (amountCents <= 0) throw PaymentRejectedException("Valor deve ser positivo")
    }
}
