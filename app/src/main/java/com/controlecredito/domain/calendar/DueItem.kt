package com.controlecredito.domain.calendar

import com.controlecredito.domain.model.ReceiptMode
import java.time.LocalDate

enum class DueKind { INTEREST, PRINCIPAL, BOTH }

enum class DueStatus { OVERDUE, TODAY, UPCOMING }

/**
 * Um recebimento combinado em aberto (agenda). Mostra somente o que foi acordado receber nesta data
 * e ainda está pendente: o principal total da dívida NÃO entra aqui, só o principal combinado
 * (modalidades "somente principal", "juros + principal" ou "livre negociação").
 * Cada empréstimo gera seu próprio item, mesmo com várias operações da pessoa no mesmo dia.
 */
data class DueItem(
    val loanId: Long,
    val periodId: Long?,
    val personId: Long,
    val personName: String,
    val mode: ReceiptMode,
    val interestCents: Long,
    val principalCents: Long,
    val dueDate: LocalDate
) {
    /** Compatibilidade: item de um único tipo. */
    constructor(
        loanId: Long, periodId: Long?, personId: Long, personName: String,
        kind: DueKind, amountCents: Long, dueDate: LocalDate
    ) : this(
        loanId, periodId, personId, personName,
        when (kind) {
            DueKind.INTEREST -> ReceiptMode.INTEREST_ONLY
            DueKind.PRINCIPAL -> ReceiptMode.PRINCIPAL_ONLY
            DueKind.BOTH -> ReceiptMode.INTEREST_AND_PRINCIPAL
        },
        if (kind == DueKind.PRINCIPAL) 0 else amountCents,
        if (kind == DueKind.PRINCIPAL) amountCents else 0,
        dueDate
    )

    val amountCents: Long get() = interestCents + principalCents

    val kind: DueKind
        get() = when {
            principalCents == 0L -> DueKind.INTEREST
            interestCents == 0L -> DueKind.PRINCIPAL
            else -> DueKind.BOTH
        }

    fun status(today: LocalDate): DueStatus = when {
        dueDate.isBefore(today) -> DueStatus.OVERDUE
        dueDate == today -> DueStatus.TODAY
        else -> DueStatus.UPCOMING
    }
}
