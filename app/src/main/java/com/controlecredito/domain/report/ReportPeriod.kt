package com.controlecredito.domain.report

import java.time.LocalDate
import java.time.ZoneId

enum class PeriodFilter(val label: String) {
    TODAY("Hoje"), LAST_7_DAYS("Últimos 7 dias"), LAST_15_DAYS("Últimos 15 dias"),
    CURRENT_MONTH("Mês atual"), PREVIOUS_MONTH("Mês anterior"), CUSTOM("Personalizado")
}

/** Intervalo fechado [start, end] em datas locais. */
data class ReportPeriod(val start: LocalDate, val end: LocalDate) {
    operator fun contains(d: LocalDate) = !d.isBefore(start) && !d.isAfter(end)
    fun startMillis(zone: ZoneId): Long = start.atStartOfDay(zone).toInstant().toEpochMilli()
    /** Exclusivo: início do dia seguinte ao fim. */
    fun endMillisExclusive(zone: ZoneId): Long = end.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
}

object ReportPeriods {
    /** Retorna null para período personalizado ausente ou inválido (início depois do fim). */
    fun resolve(filter: PeriodFilter, today: LocalDate, custom: ReportPeriod? = null): ReportPeriod? = when (filter) {
        PeriodFilter.TODAY -> ReportPeriod(today, today)
        PeriodFilter.LAST_7_DAYS -> ReportPeriod(today.minusDays(6), today)
        PeriodFilter.LAST_15_DAYS -> ReportPeriod(today.minusDays(14), today)
        PeriodFilter.CURRENT_MONTH -> ReportPeriod(today.withDayOfMonth(1), today.withDayOfMonth(today.lengthOfMonth()))
        PeriodFilter.PREVIOUS_MONTH -> today.minusMonths(1).let { ReportPeriod(it.withDayOfMonth(1), it.withDayOfMonth(it.lengthOfMonth())) }
        PeriodFilter.CUSTOM -> custom?.takeIf { !it.start.isAfter(it.end) }
    }
}
