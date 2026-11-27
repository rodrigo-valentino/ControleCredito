package com.controlecredito.domain.finance

import com.controlecredito.domain.model.LoanStatus
import com.controlecredito.domain.model.PeriodStatus

object LoanLedger {
    /** Período só de juros. Sem juros (previsto = 0) nasce quitado: não há o que cobrar. */
    fun periodStatus(expectedCents: Long, paidCents: Long): String = when {
        expectedCents <= 0 -> PeriodStatus.PAID
        paidCents <= 0 -> PeriodStatus.PENDING
        paidCents < expectedCents -> PeriodStatus.PARTIAL
        else -> PeriodStatus.PAID
    }

    /** Situação do compromisso (juros + principal combinados). */
    fun commitmentStatus(expInterest: Long, paidInterest: Long, expPrincipal: Long, paidPrincipal: Long): String {
        val expected = expInterest + expPrincipal
        val paid = minOf(paidInterest, expInterest) + minOf(paidPrincipal, expPrincipal)
        return when {
            expected <= 0 -> PeriodStatus.PAID
            paid <= 0 -> PeriodStatus.PENDING
            paid < expected -> PeriodStatus.PARTIAL
            else -> PeriodStatus.PAID
        }
    }

    fun loanStatus(principalRemainingCents: Long, hasOpenPeriod: Boolean): String =
        if (principalRemainingCents <= 0 && !hasOpenPeriod) LoanStatus.PAID else LoanStatus.ACTIVE
}
