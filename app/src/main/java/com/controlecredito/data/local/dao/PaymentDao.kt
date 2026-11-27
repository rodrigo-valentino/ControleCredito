package com.controlecredito.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import com.controlecredito.data.local.entity.PaymentAllocationEntity
import com.controlecredito.data.local.entity.PaymentEntity
import kotlinx.coroutines.flow.Flow

data class PaymentRow(
    val id: Long,
    val totalAmountCents: Long,
    val paymentDate: Long,
    val status: String,
    val notes: String?,
    val interestCents: Long,
    val principalCents: Long
)

@Dao
interface PaymentDao {
    @Query("SELECT * FROM payments WHERE loanId = :loanId ORDER BY paymentDate DESC")
    fun observeByLoan(loanId: Long): Flow<List<PaymentEntity>>

    @Query(
        """
        SELECT p.id AS id, p.totalAmountCents AS totalAmountCents, p.paymentDate AS paymentDate,
               p.status AS status, p.notes AS notes,
               COALESCE((SELECT SUM(a.amountCents) FROM payment_allocations a
                         WHERE a.paymentId = p.id AND a.allocationType = 'INTEREST'), 0) AS interestCents,
               COALESCE((SELECT SUM(a.amountCents) FROM payment_allocations a
                         WHERE a.paymentId = p.id AND a.allocationType = 'PRINCIPAL'), 0) AS principalCents
        FROM payments p WHERE p.loanId = :loanId ORDER BY p.id DESC
        """
    )
    fun observeHistory(loanId: Long): Flow<List<PaymentRow>>

    @Query("SELECT * FROM payment_allocations WHERE paymentId = :paymentId")
    suspend fun allocationsOf(paymentId: Long): List<PaymentAllocationEntity>

    @Query(
        """
        SELECT COALESCE(SUM(a.amountCents), 0) FROM payment_allocations a
        JOIN payments p ON p.id = a.paymentId
        WHERE p.loanId = :loanId AND p.status = 'RECEIVED' AND a.allocationType = 'PRINCIPAL'
        """
    )
    suspend fun principalPaid(loanId: Long): Long

    @Query("SELECT * FROM payments WHERE loanId = :loanId AND status = 'RECEIVED' ORDER BY id DESC LIMIT 1")
    suspend fun lastReceived(loanId: Long): PaymentEntity?

    @Query("UPDATE payments SET status = :status WHERE id = :id")
    suspend fun setStatus(id: Long, status: String)

    @Insert suspend fun insert(payment: PaymentEntity): Long
    @Insert suspend fun insertAllocations(items: List<PaymentAllocationEntity>)
}
