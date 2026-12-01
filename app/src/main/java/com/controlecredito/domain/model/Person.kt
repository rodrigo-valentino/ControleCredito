package com.controlecredito.domain.model

data class Person(
    val id: Long = 0,
    val name: String,
    val phone: String? = null,
    val cpf: String? = null,
    val notes: String? = null,
    val isActive: Boolean = true
)

/** Resumo de cliente para busca inteligente e lista de clientes recentes. */
data class PersonSummary(
    val person: Person,
    val totalLoans: Int = 0,
    val activeLoans: Int = 0,
    val lastActivityAt: Long = 0L
) {
    val hasLoans: Boolean get() = totalLoans > 0
    val loanSummaryText: String
        get() = when {
            totalLoans == 0 -> "Sem empréstimos"
            activeLoans > 0 -> {
                val loansLabel = if (totalLoans == 1) "1 empréstimo" else "$totalLoans empréstimos"
                val openLabel = if (activeLoans == 1) "1 em aberto" else "$activeLoans em aberto"
                "$loansLabel · $openLabel"
            }
            else -> {
                val loansLabel = if (totalLoans == 1) "1 empréstimo" else "$totalLoans empréstimos"
                "$loansLabel · Quitado"
            }
        }
}
