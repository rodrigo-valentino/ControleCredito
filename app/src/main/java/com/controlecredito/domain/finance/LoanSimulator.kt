package com.controlecredito.domain.finance

import com.controlecredito.domain.model.InterestChargeModel
import com.controlecredito.domain.model.InterestType
import com.controlecredito.domain.model.NewLoan
import com.controlecredito.domain.model.ReceiptMode
import java.math.BigInteger
import java.time.LocalDate

data class SimulatedInstallment(
    val number: Int,
    val dueDate: LocalDate,
    val interestCents: Long,
    val principalCents: Long
) {
    val totalCents: Long get() = interestCents + principalCents
}

data class LoanSimulation(
    val principalCents: Long,
    val totalInterestCents: Long,
    val totalExpectedCents: Long,
    val installmentCount: Int,
    val estimatedInstallmentCents: Long,
    val installments: List<SimulatedInstallment>,
    val isRecurringOpenEnded: Boolean
)

sealed interface DesiredInstallmentResult {
    data class Solved(
        val rateBps: Int? = null,
        val fixedInterestCents: Long? = null,
        val principalInstallmentCents: Long? = null,
        val note: String
    ) : DesiredInstallmentResult

    data class Unsupported(val reason: String) : DesiredInstallmentResult
}

/**
 * Simulador financeiro na camada Domain. Reutiliza exclusivamente [InterestCalculator],
 * [DueDateCalculator] e [CommitmentPlanner], sem duplicar regras financeiras nem usar Double/Float.
 */
object LoanSimulator {
    private const val MAX_PREVIEW_INSTALLMENTS = 60

    fun simulate(loan: NewLoan): LoanSimulation {
        val count = resolveCount(loan)
        val recurringOpenEnded =
            loan.chargeModel == InterestChargeModel.PER_PERIOD &&
                loan.receipt.mode == ReceiptMode.INTEREST_ONLY &&
                loan.installmentCount == null

        var remaining = loan.principalCents
        val list = mutableListOf<SimulatedInstallment>()

        for (index in 0 until count) {
            val due = DueDateCalculator.dueDate(loan.firstDueDate, loan.terms, index)
            val calculatedInterest = InterestCalculator.expectedForPeriod(
                chargeModel = loan.chargeModel,
                terms = loan.terms,
                originalPrincipalCents = loan.principalCents,
                currentPrincipalCents = remaining,
                installmentCount = loan.installmentCount ?: count,
                periodIndex = index
            )
            val effectiveReceipt = effectiveReceiptForIndex(loan, count, index)
            val amounts = CommitmentPlanner.amounts(effectiveReceipt, calculatedInterest, remaining)
            list += SimulatedInstallment(
                number = index + 1,
                dueDate = due,
                interestCents = amounts.interestCents,
                principalCents = amounts.principalCents
            )
            remaining = (remaining - amounts.principalCents).coerceAtLeast(0)
            if (remaining <= 0 && loan.chargeModel == InterestChargeModel.PER_PERIOD && loan.receipt.mode != ReceiptMode.INTEREST_ONLY) {
                break
            }
        }

        val totalInterest = list.sumOf { it.interestCents }
        val totalExpected = if (recurringOpenEnded) {
            loan.principalCents + totalInterest
        } else {
            val scheduledPrincipal = list.sumOf { it.principalCents }
            maxOf(loan.principalCents, scheduledPrincipal) + totalInterest
        }
        val firstInstallment = list.firstOrNull()?.totalCents ?: 0L

        return LoanSimulation(
            principalCents = loan.principalCents,
            totalInterestCents = totalInterest,
            totalExpectedCents = totalExpected,
            installmentCount = list.size,
            estimatedInstallmentCents = firstInstallment,
            installments = list,
            isRecurringOpenEnded = recurringOpenEnded
        )
    }

    /**
     * Ferramenta auxiliar: a partir do valor desejado de cada parcela, calcula uma taxa percentual (bps)
     * ou valor de juros fixo compatível quando suportado matematicamente pelo modelo escolhido.
     */
    fun solveForDesiredInstallment(
        principalCents: Long,
        desiredInstallmentCents: Long,
        installmentCount: Int?,
        chargeModel: InterestChargeModel,
        interestType: InterestType,
        receiptMode: ReceiptMode
    ): DesiredInstallmentResult {
        if (principalCents <= 0) {
            return DesiredInstallmentResult.Unsupported("Informe um valor de crédito válido primeiro.")
        }
        if (desiredInstallmentCents <= 0) {
            return DesiredInstallmentResult.Unsupported("Informe um valor desejado de parcela maior que zero.")
        }
        if (receiptMode == ReceiptMode.PRINCIPAL_ONLY) {
            return DesiredInstallmentResult.Unsupported("Na modalidade somente principal não há juros para ajustar pela parcela desejada.")
        }

        val count = installmentCount ?: 1
        if (count <= 0) {
            return DesiredInstallmentResult.Unsupported("Informe a quantidade de parcelas para calcular a taxa compatível.")
        }
        if (chargeModel == InterestChargeModel.PER_PERIOD && receiptMode != ReceiptMode.INTEREST_ONLY && count > 1) {
            return DesiredInstallmentResult.Unsupported(
                "No modelo por período sobre saldo vigente, os juros variam a cada amortização. Use 'Capital inicial' ou 'Por parcela' para definir parcela fixa."
            )
        }

        val totalDesired = try {
            Math.multiplyExact(desiredInstallmentCents, count.toLong())
        } catch (_: ArithmeticException) {
            return DesiredInstallmentResult.Unsupported("O valor total informado excede o limite suportado.")
        }

        val principalPerInstallment = if (receiptMode == ReceiptMode.INTEREST_ONLY) {
            0L
        } else {
            (principalCents + count - 1) / count
        }

        val totalInterestNeeded = if (receiptMode == ReceiptMode.INTEREST_ONLY) {
            totalDesired
        } else {
            totalDesired - principalCents
        }
        if (totalInterestNeeded < 0) {
            return DesiredInstallmentResult.Unsupported(
                "A parcela desejada é insuficiente para cobrir o valor principal em $count parcela(s)."
            )
        }

        return when (chargeModel) {
            InterestChargeModel.INITIAL_CAPITAL -> {
                when (interestType) {
                    InterestType.FIXED -> DesiredInstallmentResult.Solved(
                        fixedInterestCents = totalInterestNeeded,
                        principalInstallmentCents = principalPerInstallment.takeIf { it > 0 },
                        note = "Juros totais calculados sobre o capital inicial para $count parcela(s)."
                    )
                    InterestType.PERCENTAGE -> {
                        val bps = centsToBps(totalInterestNeeded, principalCents)
                            ?: return DesiredInstallmentResult.Unsupported("A taxa resultante excede o limite permitido.")
                        DesiredInstallmentResult.Solved(
                            rateBps = bps,
                            principalInstallmentCents = principalPerInstallment.takeIf { it > 0 },
                            note = "Taxa única sobre o capital inicial estimada para atingir a parcela desejada."
                        )
                    }
                }
            }
            InterestChargeModel.PER_INSTALLMENT, InterestChargeModel.PER_PERIOD -> {
                val interestPerInstallment = totalInterestNeeded / count
                when (interestType) {
                    InterestType.FIXED -> DesiredInstallmentResult.Solved(
                        fixedInterestCents = interestPerInstallment,
                        principalInstallmentCents = principalPerInstallment.takeIf { it > 0 },
                        note = "Valor de juros fixo por parcela calculado para a parcela desejada."
                    )
                    InterestType.PERCENTAGE -> {
                        val bps = centsToBps(interestPerInstallment, principalCents)
                            ?: return DesiredInstallmentResult.Unsupported("A taxa resultante excede o limite permitido.")
                        DesiredInstallmentResult.Solved(
                            rateBps = bps,
                            principalInstallmentCents = principalPerInstallment.takeIf { it > 0 },
                            note = "Taxa por parcela estimada sobre o capital contratado."
                        )
                    }
                }
            }
        }
    }

    /** Distribui o principal igualmente em [count] parcelas (centavos de resto nas primeiras parcelas). */
    fun principalShare(originalPrincipalCents: Long, count: Int, index: Int): Long {
        if (count <= 0 || index >= count) return 0L
        val base = originalPrincipalCents / count
        val rem = originalPrincipalCents % count
        return base + if (index.toLong() < rem) 1L else 0L
    }

    private fun resolveCount(loan: NewLoan): Int {
        loan.installmentCount?.let { return it.coerceIn(1, MAX_PREVIEW_INSTALLMENTS) }
        return when (loan.receipt.mode) {
            ReceiptMode.INTEREST_ONLY -> 1
            ReceiptMode.PRINCIPAL_ONLY, ReceiptMode.INTEREST_AND_PRINCIPAL -> {
                val inst = loan.receipt.principalInstallmentCents ?: return 1
                if (inst <= 0) 1
                else ((loan.principalCents + inst - 1) / inst).coerceAtMost(MAX_PREVIEW_INSTALLMENTS.toLong()).toInt()
            }
            ReceiptMode.FREE -> {
                val free = loan.receipt.freeAmountCents ?: return 1
                val firstInterest = InterestCalculator.expected(loan.terms, loan.principalCents)
                val firstPrincipal = (free - firstInterest).coerceAtLeast(0)
                if (firstPrincipal <= 0) 1
                else ((loan.principalCents + firstPrincipal - 1) / firstPrincipal).coerceAtMost(MAX_PREVIEW_INSTALLMENTS.toLong()).toInt()
            }
        }
    }

    private fun effectiveReceiptForIndex(loan: NewLoan, count: Int, index: Int) =
        if (loan.installmentCount != null &&
            (loan.receipt.mode == ReceiptMode.INTEREST_AND_PRINCIPAL || loan.receipt.mode == ReceiptMode.PRINCIPAL_ONLY) &&
            loan.receipt.principalInstallmentCents == null
        ) {
            loan.receipt.copy(principalInstallmentCents = principalShare(loan.principalCents, count, index))
        } else {
            loan.receipt
        }

    private fun centsToBps(interestCents: Long, principalCents: Long): Int? {
        if (principalCents <= 0) return null
        val bps = BigInteger.valueOf(interestCents)
            .multiply(BigInteger.valueOf(10_000L))
            .add(BigInteger.valueOf(principalCents / 2))
            .divide(BigInteger.valueOf(principalCents))
        if (bps > BigInteger.valueOf(Int.MAX_VALUE.toLong()) || bps < BigInteger.ZERO) return null
        return bps.toInt()
    }
}
