package com.controlecredito.core.common

import java.math.BigDecimal
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.ResolverStyle

object InputParser {
    private val brDate = DateTimeFormatter.ofPattern("dd/MM/uuuu").withResolverStyle(ResolverStyle.STRICT)

    /** "1.000,50", "1000,5", "R$ 100" → centavos. Null se inválido ou mais de 2 casas. */
    fun parseMoneyToCents(text: String): Long? {
        val n = normalizeNumber(text.replace("R$", "")) ?: return null
        return try {
            BigDecimal(n).movePointRight(2).longValueExact()
        } catch (e: ArithmeticException) { null } catch (e: NumberFormatException) { null }
    }

    /** "2" → 200 bps, "2,5" → 250 bps. Null se inválido ou mais de 2 casas. */
    fun parsePercentToBps(text: String): Int? {
        val n = normalizeNumber(text.replace("%", "")) ?: return null
        return try {
            BigDecimal(n).movePointRight(2).intValueExact()
        } catch (e: ArithmeticException) { null } catch (e: NumberFormatException) { null }
    }

    fun parseDate(text: String): LocalDate? =
        try { LocalDate.parse(text.trim(), brDate) } catch (e: Exception) { null }

    fun formatDate(date: LocalDate): String = date.format(brDate)

    fun formatMillis(ms: Long, zone: java.time.ZoneId = java.time.ZoneId.systemDefault()): String =
        formatDate(java.time.Instant.ofEpochMilli(ms).atZone(zone).toLocalDate())

    fun formatIso(iso: String): String = try { formatDate(LocalDate.parse(iso)) } catch (e: Exception) { iso }

    private fun normalizeNumber(raw: String): String? {
        val s = raw.trim().replace(" ", "")
        if (s.isEmpty() || s.startsWith("-") || s.startsWith("+")) return null
        return when {
            s.contains(',') -> s.replace(".", "").replace(',', '.')
            // sem vírgula: "1.000" é milhar (pt-BR); "10.5" é decimal
            s.count { it == '.' } >= 1 && s.substringAfterLast('.').length == 3 -> s.replace(".", "")
            else -> s
        }
    }
}
