package com.controlecredito.data.repository

import com.controlecredito.data.local.dao.PaymentDao
import com.controlecredito.domain.model.PaymentRecord
import com.controlecredito.domain.repository.PaymentRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject

class PaymentRepositoryImpl @Inject constructor(private val dao: PaymentDao) : PaymentRepository {
    override fun observeHistory(loanId: Long): Flow<List<PaymentRecord>> =
        dao.observeHistory(loanId).map { rows ->
            rows.map { PaymentRecord(it.id, it.totalAmountCents, it.paymentDate, it.status, it.notes, it.interestCents, it.principalCents) }
        }
}
