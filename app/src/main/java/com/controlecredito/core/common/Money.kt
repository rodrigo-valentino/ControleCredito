package com.controlecredito.core.common

import java.math.BigDecimal
import java.text.NumberFormat
import java.util.Locale

private val ptBr = Locale("pt", "BR")

/** Todos os valores financeiros são guardados em centavos (Long), sem Double/Float. */
fun Long.formatBrl(): String {
    val nf = NumberFormat.getCurrencyInstance(ptBr)
    return nf.format(BigDecimal.valueOf(this, 2))
}
