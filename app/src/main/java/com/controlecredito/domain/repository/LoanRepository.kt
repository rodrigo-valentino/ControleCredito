package com.controlecredito.domain.repository

import com.controlecredito.domain.model.LoanDueItem
import com.controlecredito.domain.model.LoanSummary
import com.controlecredito.domain.model.NewLoan
import kotlinx.coroutines.flow.Flow

interface LoanRepository {
    fun observeSummaries(): Flow<List<LoanSummary>>
    fun observeDueSchedule(loanId: Long): Flow<List<LoanDueItem>>

    /** Cria empréstimo + primeiro período de juros + registro de auditoria, numa única transação. */
    suspend fun create(loan: NewLoan): Long
}
