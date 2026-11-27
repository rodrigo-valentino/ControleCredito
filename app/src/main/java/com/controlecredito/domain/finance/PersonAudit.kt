package com.controlecredito.domain.finance

import com.controlecredito.domain.model.Person

object PersonAudit {
    /** CPF nunca vai inteiro para o histórico: só os 2 últimos dígitos. */
    fun maskCpf(cpf: String?): String? {
        val d = cpf?.filter { it.isDigit() } ?: return null
        if (d.isEmpty()) return null
        return if (d.length <= 2) d else "*".repeat(d.length - 2) + d.takeLast(2)
    }

    fun snapshot(p: Person): String = AuditJson.obj(
        "name" to p.name, "phone" to p.phone, "cpf" to maskCpf(p.cpf), "notes" to p.notes, "isActive" to p.isActive
    )
}
