package com.controlecredito.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import com.controlecredito.data.local.entity.AgreementEntity
import com.controlecredito.data.local.entity.CommitmentEntity
import kotlinx.coroutines.flow.Flow

data class PeriodRow(
    val id: Long,
    val dueDate: String,
    val expectedInterestCents: Long,
    val paidInterestCents: Long,
    val status: String,
    val principalBaseCents: Long,
    val mode: String,
    val calculatedInterestCents: Long,
    val agreedPrincipalCents: Long,
    val expectedPrincipalCents: Long,
    val paidPrincipalCents: Long
)

@Dao
interface CommitmentDao {
    @Query(
        """
        SELECT ip.id AS id, ip.dueDate AS dueDate, ip.interestExpectedCents AS expectedInterestCents,
               ip.interestPaidCents AS paidInterestCents, ip.status AS status,
               ip.principalBaseCents AS principalBaseCents, c.mode AS mode,
               c.calculatedInterestCents AS calculatedInterestCents, c.agreedPrincipalCents AS agreedPrincipalCents,
               c.expectedPrincipalCents AS expectedPrincipalCents, c.paidPrincipalCents AS paidPrincipalCents
        FROM interest_periods ip JOIN commitments c ON c.periodId = ip.id
        WHERE ip.loanId = :loanId ORDER BY ip.id
        """
    )
    suspend fun getPeriods(loanId: Long): List<PeriodRow>

    @Query(
        """
        SELECT ip.id AS id, ip.dueDate AS dueDate, ip.interestExpectedCents AS expectedInterestCents,
               ip.interestPaidCents AS paidInterestCents, ip.status AS status,
               ip.principalBaseCents AS principalBaseCents, c.mode AS mode,
               c.calculatedInterestCents AS calculatedInterestCents, c.agreedPrincipalCents AS agreedPrincipalCents,
               c.expectedPrincipalCents AS expectedPrincipalCents, c.paidPrincipalCents AS paidPrincipalCents
        FROM interest_periods ip JOIN commitments c ON c.periodId = ip.id
        WHERE ip.loanId = :loanId AND ip.status != 'CANCELED' ORDER BY ip.dueDate, ip.id
        """
    )
    fun observePeriods(loanId: Long): Flow<List<PeriodRow>>

    @Insert suspend fun insert(commitment: CommitmentEntity)

    @Query("UPDATE commitments SET paidPrincipalCents = :paid, expectedPrincipalCents = :expected WHERE periodId = :periodId")
    suspend fun updatePrincipal(periodId: Long, paid: Long, expected: Long)

    @Query(
        "UPDATE commitments SET agreementId = :agreementId, mode = :mode, calculatedInterestCents = :calculated, " +
            "agreedPrincipalCents = :agreed WHERE periodId = :periodId"
    )
    suspend fun updateMeta(periodId: Long, agreementId: Long, mode: String, calculated: Long, agreed: Long)

    @Insert suspend fun insertAgreement(agreement: AgreementEntity): Long

    @Query("SELECT * FROM agreements WHERE loanId = :loanId AND supersededAt IS NULL ORDER BY id DESC LIMIT 1")
    suspend fun currentAgreement(loanId: Long): AgreementEntity?

    @Query("UPDATE agreements SET supersededAt = :at WHERE id = :id")
    suspend fun supersede(id: Long, at: Long)
}
