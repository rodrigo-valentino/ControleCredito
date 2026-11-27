package com.controlecredito.domain.model

import java.time.LocalDate

/** Um vencimento (período/compromisso) do empréstimo para exibição no detalhe. */
data class LoanDueItem(
    val periodId: Long,
    val dueDate: LocalDate,
    val mode: ReceiptMode,
    val expectedInterestCents: Long,
    val paidInterestCents: Long,
    val expectedPrincipalCents: Long,
    val paidPrincipalCents: Long,
    val status: String
) {
    val totalExpectedCents: Long get() = expectedInterestCents + expectedPrincipalCents
    val totalPaidCents: Long get() = paidInterestCents + paidPrincipalCents
    val pendingCents: Long get() = (totalExpectedCents - totalPaidCents).coerceAtLeast(0)
}

enum class ThemeMode(val label: String) {
    DARK("Escuro"),
    LIGHT("Claro"),
    SYSTEM("Sistema")
}
