package com.controlecredito.data.local.dao

import androidx.room.Dao
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

/** Um recebimento combinado em aberto: SOMENTE o pendente do compromisso (nunca o saldo total da dívida). */
data class DueRow(
    val loanId: Long,
    val periodId: Long,
    val personId: Long,
    val personName: String,
    val mode: String,
    val interestCents: Long,
    val principalCents: Long,
    val dueDate: String
)

@Dao
interface CalendarDao {
    @Query(
        """
        SELECT l.id AS loanId, ip.id AS periodId, l.personId AS personId, p.name AS personName,
               c.mode AS mode,
               MAX(ip.interestExpectedCents - ip.interestPaidCents, 0) AS interestCents,
               MAX(c.expectedPrincipalCents - c.paidPrincipalCents, 0) AS principalCents,
               ip.dueDate AS dueDate
        FROM interest_periods ip
        JOIN commitments c ON c.periodId = ip.id
        JOIN loans l ON l.id = ip.loanId
        JOIN persons p ON p.id = l.personId
        WHERE ip.status NOT IN ('PAID', 'CANCELED')
        """
    )
    fun observeOpenDue(): Flow<List<DueRow>>

    @Query(
        """
        SELECT l.id AS loanId, ip.id AS periodId, l.personId AS personId, p.name AS personName,
               c.mode AS mode,
               MAX(ip.interestExpectedCents - ip.interestPaidCents, 0) AS interestCents,
               MAX(c.expectedPrincipalCents - c.paidPrincipalCents, 0) AS principalCents,
               ip.dueDate AS dueDate
        FROM interest_periods ip
        JOIN commitments c ON c.periodId = ip.id
        JOIN loans l ON l.id = ip.loanId
        JOIN persons p ON p.id = l.personId
        WHERE ip.status NOT IN ('PAID', 'CANCELED')
        """
    )
    suspend fun getOpenDue(): List<DueRow>
}
