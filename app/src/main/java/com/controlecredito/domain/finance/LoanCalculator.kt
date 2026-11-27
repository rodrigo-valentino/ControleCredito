package com.controlecredito.domain.finance

import com.controlecredito.domain.model.InterestChargeModel
import com.controlecredito.domain.model.InterestFrequency
import com.controlecredito.domain.model.InterestType
import java.math.BigInteger
import java.time.LocalDate

/** Condições de juros de um empréstimo. Valores em centavos / basis points. */
data class InterestTerms(
    val type: InterestType,
    val fixedCents: Long? = null,
    val rateBps: Int? = null,
    val frequency: InterestFrequency = InterestFrequency.MONTHLY,
    val customDays: Int? = null
) {
    init {
        when (type) {
            InterestType.FIXED -> require((fixedCents ?: -1) >= 0) { "Juros fixos inválidos" }
            InterestType.PERCENTAGE -> require((rateBps ?: -1) >= 0) { "Taxa inválida" }
        }
        if (frequency == InterestFrequency.CUSTOM) require((customDays ?: 0) > 0) { "Período personalizado inválido" }
    }
}

/** Período de juros ainda não persistido. */
data class PeriodDraft(
    val periodStart: LocalDate,
    val periodEnd: LocalDate,
    val dueDate: LocalDate,
    val principalBaseCents: Long,
    val interestExpectedCents: Long
)

object DueDateCalculator {
    /**
     * Vencimento do período [index] (0 = primeiro). Sempre calculado a partir do
     * primeiro vencimento, para preservar o dia original quando o mês permitir
     * (31/01 → 28/02 → 31/03).
     */
    fun dueDate(firstDue: LocalDate, terms: InterestTerms, index: Int): LocalDate {
        require(index >= 0)
        return when (terms.frequency) {
            InterestFrequency.MONTHLY -> firstDue.plusMonths(index.toLong())
            InterestFrequency.DAILY -> firstDue.plusDays(index.toLong())
            InterestFrequency.CUSTOM -> firstDue.plusDays(terms.customDays!!.toLong() * index)
        }
    }
}

object InterestCalculator {
    /** Juros do período. Percentual incide sobre o principal informado como base. */
    fun expected(terms: InterestTerms, principalBaseCents: Long): Long {
        require(principalBaseCents >= 0)
        return when (terms.type) {
            InterestType.FIXED -> terms.fixedCents!!
            // Arredondamento meio para cima. O produto é feito em BigInteger para que
            // principal x taxa nunca estoure o Long; só o resultado final precisa caber.
            InterestType.PERCENTAGE -> {
                val v = BigInteger.valueOf(principalBaseCents)
                    .multiply(BigInteger.valueOf(terms.rateBps!!.toLong()))
                    .add(BigInteger.valueOf(5_000L))
                    .divide(BigInteger.valueOf(10_000L))
                require(v.bitLength() < 64) { "Os juros calculados excedem o limite suportado." }
                v.toLong()
            }
        }
    }

    /**
     * Juros de um período específico considerando o [InterestChargeModel]:
     * - PER_PERIOD: incide sobre [currentPrincipalCents] (comportamento padrão validado).
     * - INITIAL_CAPITAL: calcula 1 vez sobre [originalPrincipalCents] e distribui nas [installmentCount] parcelas
     *   com ajuste exato dos centavos de resto nas primeiras parcelas.
     * - PER_INSTALLMENT: incide sobre [originalPrincipalCents] em cada parcela, sem reduzir automaticamente.
     */
    fun expectedForPeriod(
        chargeModel: InterestChargeModel,
        terms: InterestTerms,
        originalPrincipalCents: Long,
        currentPrincipalCents: Long,
        installmentCount: Int? = null,
        periodIndex: Int = 0
    ): Long = when (chargeModel) {
        InterestChargeModel.PER_PERIOD -> expected(terms, currentPrincipalCents)
        InterestChargeModel.INITIAL_CAPITAL -> {
            val count = (installmentCount ?: 1).coerceAtLeast(1)
            if (periodIndex >= count) 0L
            else {
                val totalInterest = expected(terms, originalPrincipalCents)
                val base = totalInterest / count
                val rem = totalInterest % count
                base + if (periodIndex.toLong() < rem) 1L else 0L
            }
        }
        InterestChargeModel.PER_INSTALLMENT -> {
            if (installmentCount != null && periodIndex >= installmentCount) 0L
            else expected(terms, originalPrincipalCents)
        }
    }
}

/** Fachada: toda regra de juros e vencimento passa por aqui. */
object LoanCalculator {

    fun generatePeriod(
        terms: InterestTerms,
        loanStart: LocalDate,
        firstDue: LocalDate,
        index: Int,
        principalBaseCents: Long
    ): PeriodDraft {
        val due = DueDateCalculator.dueDate(firstDue, terms, index)
        val start = if (index == 0) loanStart else DueDateCalculator.dueDate(firstDue, terms, index - 1)
        return PeriodDraft(
            periodStart = start,
            periodEnd = due,
            dueDate = due,
            principalBaseCents = principalBaseCents,
            interestExpectedCents = InterestCalculator.expected(terms, principalBaseCents)
        )
    }

    fun pendingInterest(expectedCents: Long, paidCents: Long): Long =
        (expectedCents - paidCents).coerceAtLeast(0)

    /** O próximo período só é gerado após a quitação integral do atual. */
    fun isPeriodSettled(expectedCents: Long, paidCents: Long): Boolean =
        paidCents >= expectedCents
}
