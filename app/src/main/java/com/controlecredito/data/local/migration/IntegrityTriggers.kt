package com.controlecredito.data.local.migration

/**
 * Proteções de integridade das movimentações financeiras, direto no SQLite (valem mesmo que um
 * bug ou outra parte do código tente violar a regra):
 *  - a auditoria, as alocações e as renegociações são imutáveis (sem UPDATE/DELETE);
 *  - pagamentos nunca são apagados e só o status pode mudar (estorno);
 *  - pagamentos e alocações têm valor positivo.
 * São criados com IF NOT EXISTS a cada abertura do banco, portanto valem em instalações novas e migradas.
 * Um futuro restore de backup deve recriar as tabelas dentro de uma transação própria (ver docs).
 */
object IntegrityTriggers {
    private fun block(name: String, event: String, table: String, message: String, whenClause: String = "") =
        "CREATE TRIGGER IF NOT EXISTS `$name` $event ON `$table` $whenClause BEGIN SELECT RAISE(ABORT, '$message'); END"

    val ALL: List<String> = listOf(
        "DROP TRIGGER IF EXISTS `trg_audit_logs_no_update`",
        block(
            "trg_audit_logs_no_update",
            "BEFORE UPDATE OF id, loanId, entityType, entityId, operation, oldValue, newValue, createdAt",
            "audit_logs",
            "audit_logs e imutavel"
        ),
        block(
            "trg_audit_logs_person_only_unlink",
            "BEFORE UPDATE OF personId",
            "audit_logs",
            "audit_logs e imutavel",
            "WHEN OLD.personId IS NULL OR NEW.personId IS NOT NULL OR EXISTS (SELECT 1 FROM persons WHERE id = OLD.personId)"
        ),
        block("trg_audit_logs_no_delete", "BEFORE DELETE", "audit_logs", "audit_logs e imutavel"),
        block("trg_payment_allocations_no_update", "BEFORE UPDATE", "payment_allocations", "payment_allocations e imutavel"),
        block("trg_payment_allocations_no_delete", "BEFORE DELETE", "payment_allocations", "payment_allocations e imutavel"),
        block("trg_renegotiations_no_update", "BEFORE UPDATE", "renegotiations", "renegotiations e imutavel"),
        block("trg_renegotiations_no_delete", "BEFORE DELETE", "renegotiations", "renegotiations e imutavel"),
        block("trg_payments_no_delete", "BEFORE DELETE", "payments", "pagamentos nao podem ser apagados"),
        block(
            "trg_payments_only_status_changes",
            "BEFORE UPDATE OF loanId, totalAmountCents, paymentDate, notes, createdAt", "payments",
            "somente o status do pagamento pode mudar"
        ),
        block("trg_payments_positive", "BEFORE INSERT", "payments", "valor do pagamento deve ser positivo", "WHEN NEW.totalAmountCents <= 0"),
        block(
            "trg_payment_allocations_positive", "BEFORE INSERT", "payment_allocations",
            "valor da alocacao deve ser positivo", "WHEN NEW.amountCents <= 0"
        )
    )
}
