package com.controlecredito.domain.model

/** Modalidade de recebimento combinada para um empréstimo/acordo. */
enum class ReceiptMode(val label: String) {
    INTEREST_ONLY("Somente juros"),
    PRINCIPAL_ONLY("Somente principal"),
    INTEREST_AND_PRINCIPAL("Juros + principal"),
    FREE("Livre negociação");

    val includesInterest: Boolean get() = this != PRINCIPAL_ONLY
}

/**
 * Condições de recebimento do acordo.
 * - principalInstallmentCents: principal a receber em cada vencimento (PRINCIPAL_ONLY e INTEREST_AND_PRINCIPAL).
 * - freeAmountCents: valor total combinado por vencimento (FREE); alocado primeiro aos juros do período.
 */
data class ReceiptTerms(
    val mode: ReceiptMode = ReceiptMode.INTEREST_ONLY,
    val principalInstallmentCents: Long? = null,
    val freeAmountCents: Long? = null
) {
    fun validationError(): String? = when (mode) {
        ReceiptMode.INTEREST_ONLY -> null
        ReceiptMode.PRINCIPAL_ONLY, ReceiptMode.INTEREST_AND_PRINCIPAL ->
            if ((principalInstallmentCents ?: 0) <= 0) "Informe o valor do principal a receber em cada vencimento." else null
        ReceiptMode.FREE ->
            if ((freeAmountCents ?: 0) <= 0) "Informe o valor combinado para o vencimento." else null
    }
}
