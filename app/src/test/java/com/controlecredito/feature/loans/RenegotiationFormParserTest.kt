package com.controlecredito.feature.loans

import com.controlecredito.domain.model.ReceiptMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class RenegotiationFormParserTest {
    @Test fun `juros mais principal com novo vencimento e motivo`() {
        val r = RenegotiationFormParser.parse(RenegotiationForm(ReceiptMode.INTEREST_AND_PRINCIPAL, installment = "200,00", newDueDate = "10/12/2026", reason = " acordo ")) as RenegotiationParse.Ok
        assertEquals(20_000L, r.request.receipt.principalInstallmentCents)
        assertEquals(LocalDate.of(2026, 12, 10), r.request.newDueDate)
        assertEquals("acordo", r.request.reason)
    }
    @Test fun `somente juros mantem vencimento quando vazio`() {
        val r = RenegotiationFormParser.parse(RenegotiationForm(ReceiptMode.INTEREST_ONLY)) as RenegotiationParse.Ok
        assertNull(r.request.newDueDate); assertNull(r.request.reason)
    }
    @Test fun `livre negociacao exige valor`() {
        assertTrue(RenegotiationFormParser.parse(RenegotiationForm(ReceiptMode.FREE)) is RenegotiationParse.Error)
        val ok = RenegotiationFormParser.parse(RenegotiationForm(ReceiptMode.FREE, freeAmount = "250")) as RenegotiationParse.Ok
        assertEquals(25_000L, ok.request.receipt.freeAmountCents)
    }
    @Test fun `entradas invalidas`() {
        assertTrue(RenegotiationFormParser.parse(RenegotiationForm(ReceiptMode.PRINCIPAL_ONLY, installment = "abc")) is RenegotiationParse.Error)
        assertTrue(RenegotiationFormParser.parse(RenegotiationForm(ReceiptMode.PRINCIPAL_ONLY, installment = "0")) is RenegotiationParse.Error)
        assertTrue(RenegotiationFormParser.parse(RenegotiationForm(ReceiptMode.INTEREST_ONLY, newDueDate = "31/02/2026")) is RenegotiationParse.Error)
    }
}
