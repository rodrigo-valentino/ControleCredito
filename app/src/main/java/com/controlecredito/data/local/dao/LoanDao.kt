package com.controlecredito.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import com.controlecredito.data.local.entity.LoanEntity
import com.controlecredito.domain.model.InterestFrequency
import com.controlecredito.domain.model.InterestType
import kotlinx.coroutines.flow.Flow

@Dao
interface LoanDao {
    @Query("SELECT * FROM loans ORDER BY dueDate")
    fun observeAll(): Flow<List<LoanEntity>>

    @Query("SELECT * FROM loans WHERE personId = :personId ORDER BY dueDate")
    fun observeByPerson(personId: Long): Flow<List<LoanEntity>>

    /**
     * Principal pago = alocações de PRINCIPAL de pagamentos RECEIVED (estornados não contam).
     * Juros pendentes = previstos - pagos dos períodos ainda não quitados.
     */
    @Query(
        """
        SELECT l.id AS id, l.personId AS personId, p.name AS personName,
               l.originalPrincipalCents AS originalPrincipalCents,
               COALESCE((SELECT SUM(a.amountCents)
                         FROM payment_allocations a JOIN payments pay ON pay.id = a.paymentId
                         WHERE pay.loanId = l.id AND pay.status = 'RECEIVED'
                           AND a.allocationType = 'PRINCIPAL'), 0) AS principalPaidCents,
               COALESCE((SELECT SUM(ip.interestExpectedCents - ip.interestPaidCents)
                         FROM interest_periods ip
                         WHERE ip.loanId = l.id AND ip.status NOT IN ('PAID', 'CANCELED')), 0) AS pendingInterestCents,
               COALESCE((SELECT SUM(ip.interestPaidCents)
                         FROM interest_periods ip WHERE ip.loanId = l.id), 0) AS interestReceivedCents,
               l.dueDate AS dueDate, l.status AS status,
               (SELECT a.mode FROM agreements a WHERE a.loanId = l.id AND a.supersededAt IS NULL
                ORDER BY a.id DESC LIMIT 1) AS receiptMode,
               COALESCE((SELECT ip.interestExpectedCents - ip.interestPaidCents FROM interest_periods ip
                         WHERE ip.loanId = l.id AND ip.status NOT IN ('PAID', 'CANCELED')
                         ORDER BY ip.id LIMIT 1), 0) AS nextInterestCents,
               COALESCE((SELECT c.expectedPrincipalCents - c.paidPrincipalCents FROM commitments c
                         JOIN interest_periods ip ON ip.id = c.periodId
                         WHERE ip.loanId = l.id AND ip.status NOT IN ('PAID', 'CANCELED')
                         ORDER BY ip.id LIMIT 1), 0) AS nextPrincipalCents
        FROM loans l JOIN persons p ON p.id = l.personId
        ORDER BY l.dueDate, p.name COLLATE NOCASE
        """
    )
    fun observeSummaries(): Flow<List<LoanListRow>>

    @Query("SELECT * FROM loans WHERE id = :id")
    suspend fun getById(id: Long): LoanEntity?

    @Query("UPDATE loans SET dueDate = :dueDate, status = :status WHERE id = :id")
    suspend fun updateDueAndStatus(id: Long, dueDate: String, status: String)

    @Query(
        "UPDATE loans SET interestType = :type, fixedInterestCents = :fixed, interestRateBps = :rate, " +
            "frequency = :frequency, customPeriodDays = :days WHERE id = :id"
    )
    suspend fun updateTerms(id: Long, type: InterestType, fixed: Long?, rate: Int?, frequency: InterestFrequency, days: Int?)

    @Insert
    suspend fun insert(loan: LoanEntity): Long

    @Update
    suspend fun update(loan: LoanEntity)
}
