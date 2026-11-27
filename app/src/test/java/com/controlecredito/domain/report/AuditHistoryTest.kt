package com.controlecredito.domain.report

import com.controlecredito.domain.audit.AuditCategory
import com.controlecredito.domain.audit.AuditHistory
import com.controlecredito.domain.audit.AuditRaw
import com.controlecredito.domain.audit.FlatJson
import com.controlecredito.domain.finance.AuditJson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AuditHistoryTest {
    private fun raw(op: String, old: String?, new: String?, type: String = "LOAN", id: Long = 1, at: Long = 1) =
        AuditRaw(id, 1, type, 1, op, old, new, at)

    @Test fun `leitor le o JSON gerado pelo AuditJson inclusive escapes`() {
        val json = AuditJson.obj("a" to 10, "b" to "x \"y\" \\ \n z", "c" to null, "d" to true, "e" to "ç")
        val m = FlatJson.parse(json)
        assertEquals("10", m["a"]); assertEquals("x \"y\" \\ \n z", m["b"]); assertNull(m["c"]); assertEquals("true", m["d"]); assertEquals("ç", m["e"])
        assertTrue(FlatJson.parse(null).isEmpty())
    }

    @Test fun `todas as categorias pedidas sao identificadas`() {
        val e = { r: AuditRaw -> AuditHistory.entry(r) }
        assertEquals(AuditCategory.LOAN, e(raw("LOAN_CREATE", null, """{"principalCents":100000,"receiptMode":"INTEREST_ONLY"}""")).category)
        assertEquals("Principal R$ 1.000,00 • Somente juros", e(raw("LOAN_CREATE", null, """{"principalCents":100000,"receiptMode":"INTEREST_ONLY"}""")).detail.replace('\u00a0', ' '))
        assertEquals(AuditCategory.INTEREST, e(raw("PAYMENT_INTEREST", "{}", """{"amountCents":10000}""")).category)
        assertEquals(AuditCategory.PRINCIPAL, e(raw("PAYMENT_PRINCIPAL", "{}", """{"amountCents":30000}""")).category)
        assertEquals(AuditCategory.PAYMENT, e(raw("PAYMENT_COMMITMENT", "{}", """{"amountCents":40000,"interestCents":10000,"principalCents":30000}""")).category)
        assertEquals(AuditCategory.REVERSAL, e(raw("REVERSAL", """{"amountCents":10000}""", """{"status":"REVERSED"}""")).category)
        assertEquals(AuditCategory.RENEGOTIATION, e(raw("RENEGOTIATION", """{"receiptMode":"INTEREST_ONLY","dueDate":"2026-12-01"}""", """{"receiptMode":"FREE","dueDate":"2026-12-10","reason":"acordo"}""")).category)
        assertEquals(AuditCategory.REGISTRATION, e(raw("PERSON_UPDATE", """{"name":"A","phone":null}""", """{"name":"B","phone":"1"}""", type = "PERSON")).category)
    }

    @Test fun `alteracao de vencimento mostra de-para e status isolado nao e vencimento`() {
        val due = AuditHistory.entry(raw("LOAN_UPDATE", """{"dueDate":"2026-12-01","status":"ACTIVE"}""", """{"dueDate":"2027-01-01","status":"ACTIVE"}"""))
        assertEquals(AuditCategory.DUE_DATE, due.category); assertEquals("01/12/2026 → 01/01/2027", due.detail)
        val st = AuditHistory.entry(raw("LOAN_UPDATE", """{"dueDate":"2026-12-01","status":"ACTIVE"}""", """{"dueDate":"2026-12-01","status":"PAID"}"""))
        assertEquals(AuditCategory.LOAN, st.category)
    }

    @Test fun `renegociacao descreve o que mudou`() {
        val e = AuditHistory.entry(raw("RENEGOTIATION", """{"receiptMode":"INTEREST_ONLY","dueDate":"2026-12-01"}""",
            """{"receiptMode":"FREE","dueDate":"2026-12-10","reason":"acordo verbal"}"""))
        assertEquals("Somente juros → Livre negociação • vencimento 01/12/2026 → 10/12/2026 • acordo verbal", e.detail)
    }

    @Test fun `ordena do mais recente e filtra por categoria`() {
        val rows = listOf(
            raw("PAYMENT_INTEREST", "{}", """{"amountCents":1}""", id = 1, at = 10),
            raw("REVERSAL", """{"amountCents":1}""", "{}", id = 2, at = 20),
            raw("PAYMENT_PRINCIPAL", "{}", """{"amountCents":1}""", id = 3, at = 20)
        )
        val all = AuditHistory.build(rows)
        assertEquals(listOf(3L, 2L, 1L), all.map { it.id })
        assertEquals(listOf(2L), AuditHistory.filter(all, AuditCategory.REVERSAL).map { it.id })
        assertEquals(3, AuditHistory.filter(all, null).size)
    }
}
