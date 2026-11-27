package com.controlecredito.domain.finance

import com.controlecredito.domain.model.InterestType
import com.controlecredito.domain.model.Person
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.math.BigInteger

class OverflowAndAuditTest {
    private fun pct(bps: Int) = InterestTerms(InterestType.PERCENTAGE, rateBps = bps)

    @Test fun `multiplicacao grande nao estoura e da o valor exato`() {
        val p = Long.MAX_VALUE
        val expected = BigInteger.valueOf(p).multiply(BigInteger.valueOf(200)).add(BigInteger.valueOf(5000))
            .divide(BigInteger.valueOf(10_000)).toLong()
        assertEquals(expected, InterestCalculator.expected(pct(200), p))
        assertTrue(InterestCalculator.expected(pct(200), p) > 0) // com Long puro viraria negativo
    }

    @Test fun `resultado que nao cabe em Long vira erro claro`() {
        try { InterestCalculator.expected(pct(20_000), Long.MAX_VALUE); fail() }
        catch (e: IllegalArgumentException) { assertTrue(e.message!!.contains("limite")) }
    }

    @Test fun `taxa maxima com principal pequeno funciona`() =
        assertEquals((1_000L * Int.MAX_VALUE + 5_000L) / 10_000, InterestCalculator.expected(pct(Int.MAX_VALUE), 1_000))

    @Test fun `AuditJson escapa e gera JSON valido`() {
        assertEquals("""{"a":1,"b":null,"c":true,"d":"x\"y\\z\nw"}""",
            AuditJson.obj("a" to 1L, "b" to null, "c" to true, "d" to "x\"y\\z\nw"))
        assertEquals("{}", AuditJson.obj())
        assertEquals("\"\\u0001\"", AuditJson.quote("\u0001"))
    }

    @Test fun `CPF e mascarado no historico`() {
        assertEquals("*********01", PersonAudit.maskCpf("123.456.789-01"))
        assertNull(PersonAudit.maskCpf(null))
        assertNull(PersonAudit.maskCpf("  "))
        val snap = PersonAudit.snapshot(Person(1, "Ana", "9999", "12345678901", "obs"))
        assertTrue(snap.contains("\"cpf\":\"*********01\""))
        assertTrue(!snap.contains("12345678901"))
        assertTrue(snap.contains("\"name\":\"Ana\""))
    }
}
