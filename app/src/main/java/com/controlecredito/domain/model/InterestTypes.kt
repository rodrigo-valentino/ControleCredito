package com.controlecredito.domain.model

enum class InterestType { FIXED, PERCENTAGE }

enum class InterestFrequency { DAILY, MONTHLY, CUSTOM }

/**
 * Classificação do modelo de cobrança de juros, independente de taxa fixa/percentual,
 * periodicidade e modalidade de recebimento:
 * - PER_PERIOD: modelo recorrente por período sobre o principal vigente (comportamento padrão).
 * - INITIAL_CAPITAL: taxa/valor aplicado uma única vez sobre o capital inicial e distribuído nas parcelas.
 * - PER_INSTALLMENT: juros calculados sobre o capital inicial contratado para cada parcela,
 *   sem reduzir automaticamente ao pagar parcelas.
 */
enum class InterestChargeModel(val label: String, val helperText: String) {
    PER_PERIOD(
        label = "Por período (saldo vigente)",
        helperText = "Os juros incidem a cada período sobre o saldo de principal em aberto. Permite receber somente os juros mantendo o principal."
    ),
    INITIAL_CAPITAL(
        label = "Capital inicial",
        helperText = "Os juros são calculados uma única vez sobre o valor total do crédito e distribuídos igualmente entre as parcelas."
    ),
    PER_INSTALLMENT(
        label = "Por parcela",
        helperText = "Os juros são calculados sobre o capital inicial contratado em cada parcela e não diminuem automaticamente conforme as parcelas são pagas."
    )
}

object LoanStatus { const val ACTIVE = "ACTIVE"; const val PAID = "PAID"; const val RENEGOTIATED = "RENEGOTIATED"; const val CANCELED = "CANCELED" }
object PeriodStatus { const val PENDING = "PENDING"; const val PARTIAL = "PARTIAL"; const val PAID = "PAID"; const val CANCELED = "CANCELED" }
object PaymentStatus { const val RECEIVED = "RECEIVED"; const val REVERSED = "REVERSED" }
object AllocationType { const val INTEREST = "INTEREST"; const val PRINCIPAL = "PRINCIPAL" }
