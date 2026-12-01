package com.controlecredito.domain.audit

import com.controlecredito.core.common.InputParser
import com.controlecredito.core.common.formatBrl
import com.controlecredito.domain.model.ReceiptMode
import java.time.LocalDate

/** Linha crua do audit_logs. */
data class AuditRaw(
    val id: Long, val loanId: Long?, val entityType: String, val entityId: Long,
    val operation: String, val oldValue: String?, val newValue: String?, val createdAt: Long
)

enum class AuditCategory(val label: String) {
    LOAN("Empréstimos"), PAYMENT("Pagamentos"), INTEREST("Juros"), PRINCIPAL("Principal"),
    REVERSAL("Estornos"), DUE_DATE("Vencimentos"), RENEGOTIATION("Renegociações"),
    SCHEDULE("Compromissos"), REGISTRATION("Cadastro")
}

data class AuditEntry(
    val id: Long, val loanId: Long?, val atMillis: Long,
    val category: AuditCategory, val title: String, val detail: String
)

/** Leitor mínimo para o JSON plano gerado por [com.controlecredito.domain.finance.AuditJson]. */
object FlatJson {
    fun parse(json: String?): Map<String, String?> {
        if (json == null) return emptyMap()
        val out = LinkedHashMap<String, String?>()
        var i = json.indexOf('{').takeIf { it >= 0 }?.plus(1) ?: return out
        fun skipWs() { while (i < json.length && json[i].isWhitespace()) i++ }
        fun readString(): String {
            val sb = StringBuilder(); i++ // abre aspas
            while (i < json.length && json[i] != '"') {
                if (json[i] == '\\' && i + 1 < json.length) {
                    i++
                    when (val c = json[i]) {
                        'n' -> sb.append('\n'); 'r' -> sb.append('\r'); 't' -> sb.append('\t')
                        'u' -> { sb.append(json.substring(i + 1, i + 5).toInt(16).toChar()); i += 4 }
                        else -> sb.append(c)
                    }
                } else sb.append(json[i])
                i++
            }
            i++ // fecha aspas
            return sb.toString()
        }
        while (i < json.length) {
            skipWs()
            if (i >= json.length || json[i] == '}') break
            if (json[i] == ',') { i++; continue }
            val key = readString(); skipWs(); i++ /* : */; skipWs()
            if (json[i] == '"') out[key] = readString()
            else {
                val start = i
                while (i < json.length && json[i] != ',' && json[i] != '}') i++
                val raw = json.substring(start, i).trim()
                out[key] = if (raw == "null") null else raw
            }
        }
        return out
    }
}

object AuditHistory {

    fun entry(r: AuditRaw): AuditEntry {
        val old = FlatJson.parse(r.oldValue); val new = FlatJson.parse(r.newValue)
        fun money(m: Map<String, String?>, k: String) = m[k]?.toLongOrNull()?.formatBrl()
        fun date(s: String?) = s?.let { InputParser.formatIso(it) }
        fun mode(s: String?) = s?.let { runCatching { ReceiptMode.valueOf(it).label }.getOrNull() }

        val (category, title, detail) = when (r.operation) {
            "LOAN_CREATE", "CREATE" -> if (r.entityType == "PERSON")
                Triple(AuditCategory.REGISTRATION, "Cadastro criado", new["name"].orEmpty())
            else Triple(
                AuditCategory.LOAN, "Empréstimo cadastrado",
                listOfNotNull(money(new, "principalCents")?.let { "Principal $it" }, mode(new["receiptMode"])).joinToString(" • ")
            )
            "UPDATE", "PERSON_UPDATE" -> Triple(AuditCategory.REGISTRATION, "Cadastro alterado", changed(old, new))
            "PERSON_INACTIVATE" -> Triple(AuditCategory.REGISTRATION, "Cliente inativado", new["name"].orEmpty())
            "PERSON_REACTIVATE" -> Triple(AuditCategory.REGISTRATION, "Cliente reativado", new["name"].orEmpty())
            "DELETE", "PERSON_DELETE" -> Triple(AuditCategory.REGISTRATION, "Cliente excluído", old["name"].orEmpty())
            "PAYMENT_INTEREST" -> Triple(AuditCategory.INTEREST, "Pagamento de juros", money(new, "amountCents").orEmpty())
            "PAYMENT_PRINCIPAL" -> Triple(AuditCategory.PRINCIPAL, "Amortização do principal", money(new, "amountCents").orEmpty())
            "PAYMENT_COMMITMENT" -> Triple(
                AuditCategory.PAYMENT, "Recebimento combinado",
                listOfNotNull(money(new, "interestCents")?.let { "juros $it" }, money(new, "principalCents")?.let { "principal $it" })
                    .filter { !it.endsWith("R$ 0,00") }.joinToString(" + ").ifBlank { money(new, "amountCents").orEmpty() }
            )
            "PAYMENT_PAYOFF" -> Triple(
                AuditCategory.PAYMENT, "Quitação da dívida",
                listOfNotNull(money(new, "principalCents")?.let { "principal $it" }, money(new, "interestCents")?.let { "juros $it" })
                    .filter { !it.endsWith("R$ 0,00") }.joinToString(" + ").ifBlank { money(new, "amountCents").orEmpty() }
            )
            "REVERSAL" -> Triple(AuditCategory.REVERSAL, "Estorno de pagamento", money(old, "amountCents").orEmpty())
            "LOAN_UPDATE" ->
                if (old["dueDate"] != new["dueDate"])
                    Triple(AuditCategory.DUE_DATE, "Alteração de vencimento", "${date(old["dueDate"])} → ${date(new["dueDate"])}")
                else Triple(AuditCategory.LOAN, "Situação do empréstimo", "${old["status"]} → ${new["status"]}")
            "RENEGOTIATION" -> Triple(
                AuditCategory.RENEGOTIATION, "Renegociação",
                listOfNotNull(
                    if (old["receiptMode"] != new["receiptMode"]) "${mode(old["receiptMode"])} → ${mode(new["receiptMode"])}" else null,
                    if (old["dueDate"] != new["dueDate"]) "vencimento ${date(old["dueDate"])} → ${date(new["dueDate"])}" else null,
                    new["reason"]?.takeIf { it.isNotBlank() }
                ).joinToString(" • ")
            )
            "PERIOD_CREATE" -> Triple(AuditCategory.SCHEDULE, "Compromisso gerado", "vence em ${date(new["dueDate"])}")
            "PERIOD_CANCEL" -> Triple(AuditCategory.SCHEDULE, "Compromisso cancelado", "")
            "PERIOD_UPDATE" -> Triple(AuditCategory.SCHEDULE, "Compromisso atualizado", "")
            else -> Triple(AuditCategory.SCHEDULE, r.operation, "")
        }
        return AuditEntry(r.id, r.loanId, r.createdAt, category, title, detail)
    }

    private fun changed(old: Map<String, String?>, new: Map<String, String?>): String =
        new.keys.filter { old[it] != new[it] }.joinToString(", ") { k ->
            when (k) { "name" -> "nome"; "phone" -> "telefone"; "cpf" -> "CPF"; "notes" -> "observações"; "isActive" -> "situação"; else -> k }
        }

    /** Mais recentes primeiro; empate de horário desempata pelo id. */
    fun build(rows: List<AuditRaw>): List<AuditEntry> =
        rows.sortedWith(compareByDescending<AuditRaw> { it.createdAt }.thenByDescending { it.id }).map(::entry)

    fun filter(entries: List<AuditEntry>, category: AuditCategory?): List<AuditEntry> =
        if (category == null) entries else entries.filter { it.category == category }
}
