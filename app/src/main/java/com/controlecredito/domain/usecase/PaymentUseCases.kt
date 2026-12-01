package com.controlecredito.domain.usecase

import com.controlecredito.domain.finance.PaymentProcessor
import com.controlecredito.domain.finance.PaymentRejectedException
import com.controlecredito.domain.finance.RenegotiationRequest
import com.controlecredito.domain.repository.PaymentRepository
import kotlinx.coroutines.CancellationException
import javax.inject.Inject

private suspend fun guarded(block: suspend () -> Unit): Result<Unit> = try {
    block(); Result.success(Unit)
} catch (e: CancellationException) {
    throw e
} catch (e: PaymentRejectedException) {
    Result.failure(e)
} catch (e: Exception) {
    Result.failure(IllegalStateException("Não foi possível registrar a operação."))
}

class PayInterestUseCase @Inject constructor(private val processor: PaymentProcessor) {
    suspend operator fun invoke(loanId: Long, cents: Long, notes: String? = null) =
        guarded { processor.payInterest(loanId, cents, notes) }
}

class PayPrincipalUseCase @Inject constructor(private val processor: PaymentProcessor) {
    suspend operator fun invoke(loanId: Long, cents: Long, notes: String? = null) =
        guarded { processor.payPrincipal(loanId, cents, notes) }
}

class ReceiveCommitmentUseCase @Inject constructor(private val processor: PaymentProcessor) {
    suspend operator fun invoke(loanId: Long, cents: Long, notes: String? = null) =
        guarded { processor.receive(loanId, cents, notes) }
}

class PayoffLoanUseCase @Inject constructor(private val processor: PaymentProcessor) {
    suspend operator fun invoke(loanId: Long, notes: String? = null) =
        guarded { processor.payoff(loanId, notes) }
}

class RenegotiateUseCase @Inject constructor(private val processor: PaymentProcessor) {
    suspend operator fun invoke(loanId: Long, request: RenegotiationRequest) =
        guarded { processor.renegotiate(loanId, request) }
}

class ReverseLastPaymentUseCase @Inject constructor(private val processor: PaymentProcessor) {
    suspend operator fun invoke(loanId: Long) = guarded { processor.reverseLastPayment(loanId) }
}

class ObservePaymentsUseCase @Inject constructor(private val repo: PaymentRepository) {
    operator fun invoke(loanId: Long) = repo.observeHistory(loanId)
}
