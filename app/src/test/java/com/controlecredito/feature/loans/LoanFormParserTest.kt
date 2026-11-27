package com.controlecredito.feature.loans

import com.controlecredito.domain.model.InterestChargeModel
import com.controlecredito.domain.model.InterestFrequency
import com.controlecredito.domain.model.InterestType
import com.controlecredito.domain.model.ReceiptMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LoanFormParserTest {
    private fun form(
        personId: Long? = 1, principal: String = "1.000,00", type: InterestType = InterestType.FIXED,
        value: String = "100", freq: InterestFrequency = InterestFrequency.MONTHLY, days: String = "",
        start: String = "01/11/2026", due: String = "01/12/2026"
    ) = LoanForm(personId, principal, type, value, freq, days, start, due, " obs ")

    @Test fun `exemplo do RDS juros fixos`() {
        val r = LoanFormParser.parse(form()) as ParseResult.Ok
        assertEquals(100_000L, r.loan.principalCents)
        assertEquals(10_000L, r.loan.terms.fixedCents)
        assertEquals("obs", r.loan.notes)
    }
    @Test fun `exemplo do RDS percentual 2 por cento`() {
        val r = LoanFormParser.parse(form(principal = "2000", type = InterestType.PERCENTAGE, value = "2")) as ParseResult.Ok
        assertEquals(200, r.loan.terms.rateBps)
    }
    @Test fun `erros de preenchimento`() {
        assertTrue(LoanFormParser.parse(form(personId = null)) is ParseResult.Error)
        assertTrue(LoanFormParser.parse(form(principal = "abc")) is ParseResult.Error)
        assertTrue(LoanFormParser.parse(form(due = "32/12/2026")) is ParseResult.Error)
        assertTrue(LoanFormParser.parse(form(value = "")) is ParseResult.Error)
        assertTrue(LoanFormParser.parse(form(freq = InterestFrequency.CUSTOM, days = "")) is ParseResult.Error)
    }
    @Test fun `periodo personalizado`() {
        val r = LoanFormParser.parse(form(freq = InterestFrequency.CUSTOM, days = "15")) as ParseResult.Ok
        assertEquals(15, r.loan.terms.customDays)
    }

    @Test fun `capital inicial exige parcelas e calcula principal por vencimento automaticamente`() {
        val semParcelas = LoanFormParser.parse(
            form(type = InterestType.PERCENTAGE, value = "10").copy(
                chargeModel = InterestChargeModel.INITIAL_CAPITAL,
                mode = ReceiptMode.INTEREST_AND_PRINCIPAL,
                installmentCount = ""
            )
        )
        assertTrue(semParcelas is ParseResult.Error)

        val ok = LoanFormParser.parse(
            form(type = InterestType.PERCENTAGE, value = "10").copy(
                chargeModel = InterestChargeModel.INITIAL_CAPITAL,
                mode = ReceiptMode.INTEREST_AND_PRINCIPAL,
                installmentCount = "5"
            )
        ) as ParseResult.Ok
        assertEquals(InterestChargeModel.INITIAL_CAPITAL, ok.loan.chargeModel)
        assertEquals(5, ok.loan.installmentCount)
        assertEquals(20_000L, ok.loan.receipt.principalInstallmentCents)
    }
}
