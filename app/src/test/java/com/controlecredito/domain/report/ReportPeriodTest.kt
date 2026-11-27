package com.controlecredito.domain.report

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset

class ReportPeriodTest {
    private val today = LocalDate.of(2026, 12, 15)
    private fun r(f: PeriodFilter, custom: ReportPeriod? = null, t: LocalDate = today) = ReportPeriods.resolve(f, t, custom)!!

    @Test fun `hoje e ultimos dias incluem o dia atual`() {
        assertEquals(ReportPeriod(today, today), r(PeriodFilter.TODAY))
        assertEquals(ReportPeriod(LocalDate.of(2026, 12, 9), today), r(PeriodFilter.LAST_7_DAYS))     // 7 dias contando hoje
        assertEquals(ReportPeriod(LocalDate.of(2026, 12, 1), today), r(PeriodFilter.LAST_15_DAYS))
    }

    @Test fun `mes atual e anterior com viradas de ano e bissexto`() {
        assertEquals(ReportPeriod(LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 31)), r(PeriodFilter.CURRENT_MONTH))
        assertEquals(ReportPeriod(LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 30)), r(PeriodFilter.PREVIOUS_MONTH))
        assertEquals(ReportPeriod(LocalDate.of(2025, 12, 1), LocalDate.of(2025, 12, 31)), r(PeriodFilter.PREVIOUS_MONTH, t = LocalDate.of(2026, 1, 10)))
        assertEquals(ReportPeriod(LocalDate.of(2028, 2, 1), LocalDate.of(2028, 2, 29)), r(PeriodFilter.PREVIOUS_MONTH, t = LocalDate.of(2028, 3, 31)))
        assertEquals(ReportPeriod(LocalDate.of(2027, 2, 1), LocalDate.of(2027, 2, 28)), r(PeriodFilter.CURRENT_MONTH, t = LocalDate.of(2027, 2, 3)))
    }

    @Test fun `periodo personalizado valida a ordem das datas`() {
        val c = ReportPeriod(LocalDate.of(2026, 11, 10), LocalDate.of(2026, 11, 20))
        assertEquals(c, r(PeriodFilter.CUSTOM, c))
        assertNull(ReportPeriods.resolve(PeriodFilter.CUSTOM, today, null))
        assertNull(ReportPeriods.resolve(PeriodFilter.CUSTOM, today, ReportPeriod(LocalDate.of(2026, 12, 2), LocalDate.of(2026, 12, 1))))
        assertEquals(c.start, ReportPeriods.resolve(PeriodFilter.CUSTOM, today, ReportPeriod(c.start, c.start))!!.start)
    }

    @Test fun `contem e converte para millis com fim exclusivo`() {
        val p = ReportPeriod(LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 1))
        assertTrue(LocalDate.of(2026, 12, 1) in p); assertFalse(LocalDate.of(2026, 12, 2) in p)
        assertEquals(86_400_000L, p.endMillisExclusive(ZoneOffset.UTC) - p.startMillis(ZoneOffset.UTC))
    }
}
