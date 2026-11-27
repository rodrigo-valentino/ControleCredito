package com.controlecredito.data.local.dao

import androidx.room.Dao
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

data class GeneralTotalsRow(
    val loanedInPeriodCents: Long,
    val principalReceivedCents: Long,
    val interestReceivedCents: Long,
    val totalReceivedCents: Long,
    val loanCountInPeriod: Int,
    val principalOpenCents: Long,
    val interestPendingCents: Long,
    val activeLoanCount: Int,
    val totalLoanCount: Int
)
data class MonthlyReceiptRow(val month: String, val interestCents: Long, val principalCents: Long)
data class MonthlyLoanedRow(val month: String, val loanedCents: Long)

data class PersonTotalsRow(
    val personId: Long,
    val name: String,
    val loanedCents: Long,
    val principalPaidCents: Long,
    val interestReceivedCents: Long,
    val interestPendingCents: Long,
    val renegotiationCount: Int
)
data class PersonLoanRow(val id: Long, val startDate: String, val originalPrincipalCents: Long)
data class PersonPaymentRow(
    val id: Long, val loanId: Long, val paymentDate: Long, val status: String,
    val interestCents: Long, val principalCents: Long
)
data class AuditRow(
    val id: Long, val loanId: Long?, val entityType: String, val entityId: Long,
    val operation: String, val oldValue: String?, val newValue: String?, val createdAt: Long
)
data class DueHistoryRow(val loanId: Long, val dueDate: String, val expectedCents: Long, val paidCents: Long, val status: String)

/** Todos os indicadores dos relatórios saem destas consultas; nada é calculado a partir de dados de exemplo. */
@Dao
interface ReportDao {

    /**
     * "No período": emprestado (por data do empréstimo) e recebimentos (por data do pagamento, estornos fora).
     * "Posição atual": principal em aberto e juros pendentes, independentes do filtro.
     */
    @Query(
        """
        SELECT
          COALESCE((SELECT SUM(originalPrincipalCents) FROM loans WHERE startDate BETWEEN :from AND :to), 0) AS loanedInPeriodCents,
          COALESCE((SELECT SUM(a.amountCents) FROM payment_allocations a
                    JOIN payments p ON p.id = a.paymentId
                    WHERE p.status = 'RECEIVED' AND a.allocationType = 'PRINCIPAL'
                      AND p.paymentDate >= :fromMs AND p.paymentDate < :toMs), 0) AS principalReceivedCents,
          COALESCE((SELECT SUM(a.amountCents) FROM payment_allocations a
                    JOIN payments p ON p.id = a.paymentId
                    WHERE p.status = 'RECEIVED' AND a.allocationType = 'INTEREST'
                      AND p.paymentDate >= :fromMs AND p.paymentDate < :toMs), 0) AS interestReceivedCents,
          COALESCE((SELECT SUM(totalAmountCents) FROM payments
                    WHERE status = 'RECEIVED' AND paymentDate >= :fromMs AND paymentDate < :toMs), 0) AS totalReceivedCents,
          (SELECT COUNT(*) FROM loans WHERE startDate BETWEEN :from AND :to) AS loanCountInPeriod,
          COALESCE((SELECT SUM(originalPrincipalCents) FROM loans), 0)
            - COALESCE((SELECT SUM(a.amountCents) FROM payment_allocations a
                        JOIN payments p ON p.id = a.paymentId
                        WHERE p.status = 'RECEIVED' AND a.allocationType = 'PRINCIPAL'), 0) AS principalOpenCents,
          COALESCE((SELECT SUM(interestExpectedCents - interestPaidCents) FROM interest_periods
                    WHERE status NOT IN ('PAID', 'CANCELED')), 0) AS interestPendingCents,
          (SELECT COUNT(*) FROM loans WHERE status = 'ACTIVE') AS activeLoanCount,
          (SELECT COUNT(*) FROM loans) AS totalLoanCount
        """
    )
    fun observeTotals(from: String, to: String, fromMs: Long, toMs: Long): Flow<GeneralTotalsRow>

    @Query(
        """
        SELECT strftime('%Y-%m', p.paymentDate / 1000, 'unixepoch', 'localtime') AS month,
               COALESCE(SUM(CASE WHEN a.allocationType = 'INTEREST' THEN a.amountCents END), 0) AS interestCents,
               COALESCE(SUM(CASE WHEN a.allocationType = 'PRINCIPAL' THEN a.amountCents END), 0) AS principalCents
        FROM payments p JOIN payment_allocations a ON a.paymentId = p.id
        WHERE p.status = 'RECEIVED' AND p.paymentDate >= :fromMs AND p.paymentDate < :toMs
        GROUP BY month ORDER BY month
        """
    )
    fun observeMonthlyReceipts(fromMs: Long, toMs: Long): Flow<List<MonthlyReceiptRow>>

    @Query(
        """
        SELECT substr(startDate, 1, 7) AS month, SUM(originalPrincipalCents) AS loanedCents
        FROM loans WHERE startDate BETWEEN :from AND :to GROUP BY month ORDER BY month
        """
    )
    fun observeMonthlyLoaned(from: String, to: String): Flow<List<MonthlyLoanedRow>>

    @Query(
        """
        SELECT pe.id AS personId, pe.name AS name,
          COALESCE((SELECT SUM(l.originalPrincipalCents) FROM loans l WHERE l.personId = pe.id), 0) AS loanedCents,
          COALESCE((SELECT SUM(a.amountCents) FROM payment_allocations a
                    JOIN payments p ON p.id = a.paymentId JOIN loans l ON l.id = p.loanId
                    WHERE l.personId = pe.id AND p.status = 'RECEIVED'
                      AND a.allocationType = 'PRINCIPAL'), 0) AS principalPaidCents,
          COALESCE((SELECT SUM(a.amountCents) FROM payment_allocations a
                    JOIN payments p ON p.id = a.paymentId JOIN loans l ON l.id = p.loanId
                    WHERE l.personId = pe.id AND p.status = 'RECEIVED'
                      AND a.allocationType = 'INTEREST'), 0) AS interestReceivedCents,
          COALESCE((SELECT SUM(ip.interestExpectedCents - ip.interestPaidCents) FROM interest_periods ip
                    JOIN loans l ON l.id = ip.loanId
                    WHERE l.personId = pe.id AND ip.status NOT IN ('PAID', 'CANCELED')), 0) AS interestPendingCents,
          (SELECT COUNT(*) FROM renegotiations r JOIN loans l ON l.id = r.loanId
           WHERE l.personId = pe.id) AS renegotiationCount
        FROM persons pe WHERE pe.id = :personId
        """
    )
    fun observePersonTotals(personId: Long): Flow<PersonTotalsRow?>

    @Query("SELECT id, startDate, originalPrincipalCents FROM loans WHERE personId = :personId")
    fun observePersonLoans(personId: Long): Flow<List<PersonLoanRow>>

    @Query(
        """
        SELECT p.id AS id, p.loanId AS loanId, p.paymentDate AS paymentDate, p.status AS status,
               COALESCE((SELECT SUM(a.amountCents) FROM payment_allocations a
                         WHERE a.paymentId = p.id AND a.allocationType = 'INTEREST'), 0) AS interestCents,
               COALESCE((SELECT SUM(a.amountCents) FROM payment_allocations a
                         WHERE a.paymentId = p.id AND a.allocationType = 'PRINCIPAL'), 0) AS principalCents
        FROM payments p JOIN loans l ON l.id = p.loanId
        WHERE l.personId = :personId
        """
    )
    fun observePersonPayments(personId: Long): Flow<List<PersonPaymentRow>>

    @Query(
        """
        SELECT ip.loanId AS loanId, ip.dueDate AS dueDate, ip.interestExpectedCents AS expectedCents,
               ip.interestPaidCents AS paidCents, ip.status AS status
        FROM interest_periods ip JOIN loans l ON l.id = ip.loanId
        WHERE l.personId = :personId AND ip.status != 'CANCELED'
        """
    )
    fun observeDueHistory(personId: Long): Flow<List<DueHistoryRow>>

    /** Histórico de auditoria da pessoa (empréstimos, pagamentos, estornos, vencimentos, renegociações). */
    @Query(
        """
        SELECT id, loanId, entityType, entityId, operation, oldValue, newValue, createdAt
        FROM audit_logs WHERE personId = :personId ORDER BY createdAt DESC, id DESC
        """
    )
    fun observePersonAudit(personId: Long): Flow<List<AuditRow>>
}
