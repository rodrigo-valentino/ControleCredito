package com.controlecredito.domain.calendar

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.TemporalAdjusters

enum class CalendarMode { DAY, WEEK, MONTH, LIST }

data class DateRange(val start: LocalDate, val end: LocalDate) {
    operator fun contains(d: LocalDate) = !d.isBefore(start) && !d.isAfter(end)
}

object CalendarEngine {
    val DEFAULT_WEEK_START: DayOfWeek = DayOfWeek.SUNDAY

    private val order = compareBy<DueItem>({ it.dueDate }, { it.personName.lowercase() }, { it.loanId }, { it.kind })

    fun chronological(items: List<DueItem>): List<DueItem> = items.sortedWith(order)

    fun forDay(items: List<DueItem>, day: LocalDate): List<DueItem> =
        items.filter { it.dueDate == day }.sortedWith(order)

    fun weekRange(anchor: LocalDate, weekStart: DayOfWeek = DEFAULT_WEEK_START): DateRange {
        val start = anchor.with(TemporalAdjusters.previousOrSame(weekStart))
        return DateRange(start, start.plusDays(6))
    }

    /** Os 7 dias da semana, inclusive os sem vencimentos. */
    fun forWeek(items: List<DueItem>, anchor: LocalDate, weekStart: DayOfWeek = DEFAULT_WEEK_START): Map<LocalDate, List<DueItem>> {
        val r = weekRange(anchor, weekStart)
        return (0..6).associate { i -> r.start.plusDays(i.toLong()).let { it to forDay(items, it) } }
    }

    /** Somente os dias do mês que têm vencimentos. */
    fun forMonth(items: List<DueItem>, month: YearMonth): Map<LocalDate, List<DueItem>> =
        items.filter { YearMonth.from(it.dueDate) == month }
            .sortedWith(order).groupBy { it.dueDate }.toSortedMap()

    /** Grade do mês em semanas de 7 células; null = dia fora do mês. */
    fun monthGrid(month: YearMonth, weekStart: DayOfWeek = DEFAULT_WEEK_START): List<List<LocalDate?>> {
        val first = month.atDay(1)
        val lead = Math.floorMod(first.dayOfWeek.value - weekStart.value, 7)
        val cells = MutableList<LocalDate?>(lead) { null } + (1..month.lengthOfMonth()).map { month.atDay(it) }
        return cells.chunked(7).map { week -> week + List(7 - week.size) { null } }
    }

    fun totalCents(items: List<DueItem>): Long = items.sumOf { it.amountCents }
}
