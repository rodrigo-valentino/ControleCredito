package com.controlecredito.domain.repository

import com.controlecredito.domain.model.PaymentRecord
import kotlinx.coroutines.flow.Flow

interface PaymentRepository {
    fun observeHistory(loanId: Long): Flow<List<PaymentRecord>>
}
