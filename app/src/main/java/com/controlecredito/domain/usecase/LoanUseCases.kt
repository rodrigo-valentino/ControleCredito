package com.controlecredito.domain.usecase

import com.controlecredito.domain.finance.DesiredInstallmentResult
import com.controlecredito.domain.finance.LoanSimulation
import com.controlecredito.domain.finance.LoanSimulator
import com.controlecredito.domain.finance.LoanValidator
import com.controlecredito.domain.model.InterestChargeModel
import com.controlecredito.domain.model.InterestType
import com.controlecredito.domain.model.NewLoan
import com.controlecredito.domain.model.ReceiptMode
import com.controlecredito.domain.repository.LoanRepository
import com.controlecredito.domain.repository.PersonRepository
import kotlinx.coroutines.CancellationException
import javax.inject.Inject

class ObserveLoansUseCase @Inject constructor(private val repo: LoanRepository) {
    operator fun invoke() = repo.observeSummaries()
}

class ObserveLoanDueScheduleUseCase @Inject constructor(private val repo: LoanRepository) {
    operator fun invoke(loanId: Long) = repo.observeDueSchedule(loanId)
}

class SimulateLoanUseCase @Inject constructor() {
    operator fun invoke(loan: NewLoan): LoanSimulation = LoanSimulator.simulate(loan)

    fun solveDesiredInstallment(
        principalCents: Long,
        desiredInstallmentCents: Long,
        installmentCount: Int?,
        chargeModel: InterestChargeModel,
        interestType: InterestType,
        receiptMode: ReceiptMode
    ): DesiredInstallmentResult = LoanSimulator.solveForDesiredInstallment(
        principalCents = principalCents,
        desiredInstallmentCents = desiredInstallmentCents,
        installmentCount = installmentCount,
        chargeModel = chargeModel,
        interestType = interestType,
        receiptMode = receiptMode
    )
}

class CreateLoanUseCase @Inject constructor(
    private val repo: LoanRepository,
    private val personRepo: PersonRepository
) {
    suspend operator fun invoke(loan: NewLoan): Result<Long> {
        val person = personRepo.getById(loan.personId)
        LoanValidator.validate(loan, person)?.let { return Result.failure(IllegalArgumentException(it)) }
        return try {
            Result.success(repo.create(loan))
        } catch (e: CancellationException) {
            throw e
        } catch (e: IllegalArgumentException) {
            Result.failure(e)
        } catch (e: Exception) {
            Result.failure(IllegalStateException("Não foi possível salvar o empréstimo."))
        }
    }
}
