package com.controlecredito.core.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class InputParserTest {
    @Test fun `dinheiro em formatos brasileiros`() {
        assertEquals(100_000L, InputParser.parseMoneyToCents("1000"))
        assertEquals(100_050L, InputParser.parseMoneyToCents("1.000,50"))
        assertEquals(100_000L, InputParser.parseMoneyToCents("R$ 1.000,00"))
        assertEquals(100_000L, InputParser.parseMoneyToCents("1.000"))
        assertEquals(1_050L, InputParser.parseMoneyToCents("10.5"))
        assertEquals(50L, InputParser.parseMoneyToCents("0,5"))
    }
    @Test fun `dinheiro invalido`() {
        assertNull(InputParser.parseMoneyToCents(""))
        assertNull(InputParser.parseMoneyToCents("abc"))
        assertNull(InputParser.parseMoneyToCents("-10"))
        assertNull(InputParser.parseMoneyToCents("10,123"))
    }
    @Test fun `percentual para basis points`() {
        assertEquals(200, InputParser.parsePercentToBps("2"))
        assertEquals(250, InputParser.parsePercentToBps("2,5%"))
        assertEquals(25, InputParser.parsePercentToBps("0,25"))
        assertNull(InputParser.parsePercentToBps("2,555"))
        assertNull(InputParser.parsePercentToBps("x"))
    }
    @Test fun `datas estritas`() {
        assertEquals(LocalDate.of(2026, 12, 1), InputParser.parseDate("01/12/2026"))
        assertNull(InputParser.parseDate("31/02/2026"))
        assertNull(InputParser.parseDate("1/12/2026"))
        assertNull(InputParser.parseDate("2026-12-01"))
        assertEquals("01/12/2026", InputParser.formatIso("2026-12-01"))
    }
}
