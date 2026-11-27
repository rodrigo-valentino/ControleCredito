package com.controlecredito.data.local.migration

/**
 * SQL da migração 1 → 2 (sem dependências do Android, para ser validável fora do dispositivo).
 *
 * v2 adiciona a agenda de recebimentos: tabelas `agreements` (acordo/modalidade) e `commitments`
 * (compromisso 1:1 com o período de juros). NENHUMA tabela existente é recriada, alterada ou apagada:
 * os dados cadastrados (pessoas, empréstimos, pagamentos, auditoria...) são preservados e os
 * empréstimos antigos recebem um acordo e compromissos equivalentes ao comportamento anterior.
 */
object MigrationSql {

    private const val OPEN_PERIOD_EXISTS =
        "EXISTS (SELECT 1 FROM interest_periods ip WHERE ip.loanId = l.id AND ip.status NOT IN ('PAID', 'CANCELED'))"

    private const val REMAINING =
        "(l.originalPrincipalCents - COALESCE((SELECT SUM(a.amountCents) FROM payment_allocations a " +
            "JOIN payments p ON p.id = a.paymentId WHERE p.loanId = l.id AND p.status = 'RECEIVED' " +
            "AND a.allocationType = 'PRINCIPAL'), 0))"

    /** Empréstimo ativo, sem período de juros em aberto e com principal a receber (ex.: juros R$ 0,00). */
    private const val PRINCIPAL_ONLY_CASE = "(l.status = 'ACTIVE' AND NOT $OPEN_PERIOD_EXISTS AND $REMAINING > 0)"

    val V1_TO_V2: List<String> = listOf(
        "CREATE TABLE IF NOT EXISTS `agreements` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
            "`loanId` INTEGER NOT NULL, `mode` TEXT NOT NULL, `principalInstallmentCents` INTEGER, " +
            "`freeAmountCents` INTEGER, `anchorDueDate` TEXT NOT NULL, `anchorIndex` INTEGER NOT NULL, " +
            "`createdAt` INTEGER NOT NULL, `supersededAt` INTEGER, " +
            "FOREIGN KEY(`loanId`) REFERENCES `loans`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT )",
        "CREATE INDEX IF NOT EXISTS `index_agreements_loanId` ON `agreements` (`loanId`)",

        "CREATE TABLE IF NOT EXISTS `commitments` (`periodId` INTEGER NOT NULL, `loanId` INTEGER NOT NULL, " +
            "`agreementId` INTEGER NOT NULL, `mode` TEXT NOT NULL, `calculatedInterestCents` INTEGER NOT NULL, " +
            "`agreedPrincipalCents` INTEGER NOT NULL, `expectedPrincipalCents` INTEGER NOT NULL, " +
            "`paidPrincipalCents` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL, PRIMARY KEY(`periodId`), " +
            "FOREIGN KEY(`periodId`) REFERENCES `interest_periods`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT , " +
            "FOREIGN KEY(`loanId`) REFERENCES `loans`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT , " +
            "FOREIGN KEY(`agreementId`) REFERENCES `agreements`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT )",
        "CREATE INDEX IF NOT EXISTS `index_commitments_loanId` ON `commitments` (`loanId`)",
        "CREATE INDEX IF NOT EXISTS `index_commitments_agreementId` ON `commitments` (`agreementId`)",

        // 1) um acordo por empréstimo: juros (como era) ou, se não há juros em aberto, somente principal
        "INSERT INTO agreements (loanId, mode, principalInstallmentCents, freeAmountCents, anchorDueDate, anchorIndex, createdAt, supersededAt) " +
            "SELECT l.id, " +
            "CASE WHEN $PRINCIPAL_ONLY_CASE THEN 'PRINCIPAL_ONLY' ELSE 'INTEREST_ONLY' END, " +
            "CASE WHEN $PRINCIPAL_ONLY_CASE THEN $REMAINING ELSE NULL END, " +
            "NULL, " +
            "CASE WHEN $PRINCIPAL_ONLY_CASE THEN l.dueDate ELSE COALESCE((SELECT ip.dueDate FROM interest_periods ip " +
            "WHERE ip.loanId = l.id AND ip.status != 'CANCELED' ORDER BY ip.id LIMIT 1), l.dueDate) END, " +
            "CASE WHEN $PRINCIPAL_ONLY_CASE THEN (SELECT COUNT(*) FROM interest_periods ip " +
            "WHERE ip.loanId = l.id AND ip.status != 'CANCELED') ELSE 0 END, " +
            "l.createdAt, NULL FROM loans l",

        // 2) empréstimos sem juros: o principal restante vira um compromisso na data do empréstimo
        "INSERT INTO interest_periods (loanId, periodStart, periodEnd, dueDate, principalBaseCents, interestExpectedCents, interestPaidCents, status, createdAt) " +
            "SELECT l.id, COALESCE((SELECT MAX(ip.dueDate) FROM interest_periods ip WHERE ip.loanId = l.id AND ip.status != 'CANCELED'), l.startDate), " +
            "l.dueDate, l.dueDate, a.principalInstallmentCents, 0, 0, 'PENDING', l.createdAt " +
            "FROM loans l JOIN agreements a ON a.loanId = l.id WHERE a.mode = 'PRINCIPAL_ONLY'",

        // 3) compromissos: os recém-criados (somente principal)...
        "INSERT INTO commitments (periodId, loanId, agreementId, mode, calculatedInterestCents, agreedPrincipalCents, expectedPrincipalCents, paidPrincipalCents, createdAt) " +
            "SELECT ip.id, ip.loanId, a.id, 'PRINCIPAL_ONLY', 0, ip.principalBaseCents, ip.principalBaseCents, 0, ip.createdAt " +
            "FROM interest_periods ip JOIN agreements a ON a.loanId = ip.loanId AND a.mode = 'PRINCIPAL_ONLY' " +
            "WHERE ip.status = 'PENDING' AND ip.interestExpectedCents = 0",

        // ... e todos os demais períodos (inclusive cancelados) como somente juros, preservando o histórico
        "INSERT INTO commitments (periodId, loanId, agreementId, mode, calculatedInterestCents, agreedPrincipalCents, expectedPrincipalCents, paidPrincipalCents, createdAt) " +
            "SELECT ip.id, ip.loanId, a.id, 'INTEREST_ONLY', ip.interestExpectedCents, 0, 0, 0, ip.createdAt " +
            "FROM interest_periods ip JOIN agreements a ON a.loanId = ip.loanId " +
            "WHERE ip.id NOT IN (SELECT periodId FROM commitments)"
    )

    /**
     * SQL da migração 2 → 3:
     *  - adiciona `isActive` em `persons` (padrão 1 = ativo), preservando todos os cadastros;
     *  - recria `audit_logs` apenas para alterar a FK de `personId` de RESTRICT para SET NULL,
     *    mantendo todos os registros, IDs, timestamps, operações e snapshots históricos intactos.
     */
    val V2_TO_V3: List<String> = listOf(
        "ALTER TABLE `persons` ADD COLUMN `isActive` INTEGER NOT NULL DEFAULT 1",
        "DROP TRIGGER IF EXISTS `trg_audit_logs_no_update`",
        "DROP TRIGGER IF EXISTS `trg_audit_logs_person_only_unlink`",
        "DROP TRIGGER IF EXISTS `trg_audit_logs_no_delete`",
        "CREATE TABLE IF NOT EXISTS `audit_logs_new` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
            "`loanId` INTEGER, `personId` INTEGER, `entityType` TEXT NOT NULL, `entityId` INTEGER NOT NULL, " +
            "`operation` TEXT NOT NULL, `oldValue` TEXT, `newValue` TEXT, `createdAt` INTEGER NOT NULL, " +
            "FOREIGN KEY(`loanId`) REFERENCES `loans`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT , " +
            "FOREIGN KEY(`personId`) REFERENCES `persons`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL )",
        "INSERT INTO `audit_logs_new` (`id`, `loanId`, `personId`, `entityType`, `entityId`, `operation`, `oldValue`, `newValue`, `createdAt`) " +
            "SELECT `id`, `loanId`, `personId`, `entityType`, `entityId`, `operation`, `oldValue`, `newValue`, `createdAt` FROM `audit_logs`",
        "DROP TABLE `audit_logs`",
        "ALTER TABLE `audit_logs_new` RENAME TO `audit_logs`",
        "CREATE INDEX IF NOT EXISTS `index_audit_logs_loanId` ON `audit_logs` (`loanId`)",
        "CREATE INDEX IF NOT EXISTS `index_audit_logs_personId` ON `audit_logs` (`personId`)"
    )

    /**
     * SQL da migração 3 → 4:
     *  - adiciona `chargeModel` (padrão 'PER_PERIOD') e `installmentCount` (opcional) em `loans`,
     *    preservando 100% dos empréstimos, pagamentos, compromissos, acordos e auditoria existentes.
     */
    val V3_TO_V4: List<String> = listOf(
        "ALTER TABLE `loans` ADD COLUMN `chargeModel` TEXT NOT NULL DEFAULT 'PER_PERIOD'",
        "ALTER TABLE `loans` ADD COLUMN `installmentCount` INTEGER DEFAULT NULL"
    )
}
