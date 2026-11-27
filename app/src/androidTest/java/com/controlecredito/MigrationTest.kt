package com.controlecredito

import android.database.sqlite.SQLiteConstraintException
import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.controlecredito.core.database.AppDatabase
import com.controlecredito.data.local.migration.IntegrityTriggers
import com.controlecredito.data.local.migration.Migrations
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Testes instrumentados das migrações Room (1 → 2 → 3 e 2 → 3), validando preservação total de dados,
 * integridade de chaves estrangeiras e desvinculação de auditoria (SET NULL) na exclusão de pessoa sem empréstimos.
 */
@RunWith(AndroidJUnit4::class)
class MigrationTest {
    private val dbName1To4 = "migration-test-1-4"
    private val dbName2To3 = "migration-test-2-3"
    private val dbName3To4 = "migration-test-3-4"

    @get:Rule
    val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), AppDatabase::class.java)

    private fun createV1Database(name: String) {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        ctx.deleteDatabase(name)
        val config = SupportSQLiteOpenHelper.Configuration.builder(ctx)
            .name(name)
            .callback(object : SupportSQLiteOpenHelper.Callback(1) {
                override fun onCreate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                    db.execSQL("CREATE TABLE `persons` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `phone` TEXT, `cpf` TEXT, `notes` TEXT, `createdAt` INTEGER NOT NULL)")
                    db.execSQL("CREATE TABLE `loans` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `personId` INTEGER NOT NULL, `originalPrincipalCents` INTEGER NOT NULL, `interestType` TEXT NOT NULL, `fixedInterestCents` INTEGER, `interestRateBps` INTEGER, `frequency` TEXT NOT NULL, `customPeriodDays` INTEGER, `startDate` TEXT NOT NULL, `dueDate` TEXT NOT NULL, `notes` TEXT, `status` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, FOREIGN KEY(`personId`) REFERENCES `persons`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT )")
                    db.execSQL("CREATE INDEX `index_loans_personId` ON `loans` (`personId`)")
                    db.execSQL("CREATE TABLE `interest_periods` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `loanId` INTEGER NOT NULL, `periodStart` TEXT NOT NULL, `periodEnd` TEXT NOT NULL, `dueDate` TEXT NOT NULL, `principalBaseCents` INTEGER NOT NULL, `interestExpectedCents` INTEGER NOT NULL, `interestPaidCents` INTEGER NOT NULL, `status` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, FOREIGN KEY(`loanId`) REFERENCES `loans`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT )")
                    db.execSQL("CREATE INDEX `index_interest_periods_loanId` ON `interest_periods` (`loanId`)")
                    db.execSQL("CREATE TABLE `payments` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `loanId` INTEGER NOT NULL, `totalAmountCents` INTEGER NOT NULL, `paymentDate` INTEGER NOT NULL, `notes` TEXT, `status` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, FOREIGN KEY(`loanId`) REFERENCES `loans`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT )")
                    db.execSQL("CREATE INDEX `index_payments_loanId` ON `payments` (`loanId`)")
                    db.execSQL("CREATE TABLE `payment_allocations` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `paymentId` INTEGER NOT NULL, `interestPeriodId` INTEGER, `allocationType` TEXT NOT NULL, `amountCents` INTEGER NOT NULL, FOREIGN KEY(`paymentId`) REFERENCES `payments`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT , FOREIGN KEY(`interestPeriodId`) REFERENCES `interest_periods`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT )")
                    db.execSQL("CREATE INDEX `index_payment_allocations_paymentId` ON `payment_allocations` (`paymentId`)")
                    db.execSQL("CREATE INDEX `index_payment_allocations_interestPeriodId` ON `payment_allocations` (`interestPeriodId`)")
                    db.execSQL("CREATE TABLE `reminders` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `loanId` INTEGER NOT NULL, `interestPeriodId` INTEGER, `type` TEXT NOT NULL, `daysBefore` INTEGER NOT NULL, `remindAt` INTEGER NOT NULL, `active` INTEGER NOT NULL, `sentAt` INTEGER, `createdAt` INTEGER NOT NULL, FOREIGN KEY(`loanId`) REFERENCES `loans`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT , FOREIGN KEY(`interestPeriodId`) REFERENCES `interest_periods`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT )")
                    db.execSQL("CREATE INDEX `index_reminders_loanId` ON `reminders` (`loanId`)")
                    db.execSQL("CREATE INDEX `index_reminders_interestPeriodId` ON `reminders` (`interestPeriodId`)")
                    db.execSQL("CREATE TABLE `renegotiations` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `loanId` INTEGER NOT NULL, `previousDueDate` TEXT NOT NULL, `newDueDate` TEXT NOT NULL, `previousInterestType` TEXT NOT NULL, `previousFixedInterestCents` INTEGER, `previousInterestRateBps` INTEGER, `newInterestType` TEXT NOT NULL, `newFixedInterestCents` INTEGER, `newInterestRateBps` INTEGER, `reason` TEXT, `createdAt` INTEGER NOT NULL, FOREIGN KEY(`loanId`) REFERENCES `loans`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT )")
                    db.execSQL("CREATE INDEX `index_renegotiations_loanId` ON `renegotiations` (`loanId`)")
                    db.execSQL("CREATE TABLE `audit_logs` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `loanId` INTEGER, `personId` INTEGER, `entityType` TEXT NOT NULL, `entityId` INTEGER NOT NULL, `operation` TEXT NOT NULL, `oldValue` TEXT, `newValue` TEXT, `createdAt` INTEGER NOT NULL, FOREIGN KEY(`loanId`) REFERENCES `loans`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT , FOREIGN KEY(`personId`) REFERENCES `persons`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT )")
                    db.execSQL("CREATE INDEX `index_audit_logs_loanId` ON `audit_logs` (`loanId`)")
                    db.execSQL("CREATE INDEX `index_audit_logs_personId` ON `audit_logs` (`personId`)")
                    db.execSQL("CREATE TABLE `settings` (`key` TEXT NOT NULL, `value` TEXT NOT NULL, PRIMARY KEY(`key`))")
                }

                override fun onUpgrade(db: androidx.sqlite.db.SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
            })
            .build()
        FrameworkSQLiteOpenHelperFactory().create(config).use { openHelper ->
            val db = openHelper.writableDatabase
            db.execSQL("INSERT INTO persons(id,name,phone,cpf,notes,createdAt) VALUES(1,'Ana',NULL,NULL,NULL,1)")
            db.execSQL(
                "INSERT INTO loans(id,personId,originalPrincipalCents,interestType,fixedInterestCents,interestRateBps,frequency," +
                    "customPeriodDays,startDate,dueDate,notes,status,createdAt) VALUES(1,1,100000,'FIXED',10000,NULL,'MONTHLY',NULL," +
                    "'2026-11-01','2026-12-01',NULL,'ACTIVE',1)"
            )
            db.execSQL(
                "INSERT INTO interest_periods(id,loanId,periodStart,periodEnd,dueDate,principalBaseCents,interestExpectedCents," +
                    "interestPaidCents,status,createdAt) VALUES(1,1,'2026-11-01','2026-12-01','2026-12-01',100000,10000,0,'PENDING',1)"
            )
        }
    }

    @Test
    fun migrate1To4_preservesDataAndCreatesAgendaActiveFlagAndChargeModel() {
        createV1Database(dbName1To4)

        val db = helper.runMigrationsAndValidate(dbName1To4, 4, true, *Migrations.ALL)

        db.query("SELECT COUNT(*), MIN(isActive) FROM persons").use {
            it.moveToFirst()
            assertEquals(1, it.getInt(0))
            assertEquals(1, it.getInt(1))
        }
        db.query("SELECT COUNT(*), MIN(chargeModel) FROM loans").use {
            it.moveToFirst()
            assertEquals(1, it.getInt(0))
            assertEquals("PER_PERIOD", it.getString(1))
        }
        db.query("SELECT mode FROM agreements WHERE loanId = 1").use { it.moveToFirst(); assertEquals("INTEREST_ONLY", it.getString(0)) }
        db.query("SELECT interestExpectedCents FROM commitments c JOIN interest_periods ip ON ip.id = c.periodId").use {
            it.moveToFirst(); assertEquals(10000, it.getInt(0))
        }
        db.close()
    }

    @Test
    fun migrate3To4_preservesLoansAndSetsDefaultChargeModel() {
        helper.createDatabase(dbName3To4, 3).apply {
            execSQL("PRAGMA foreign_keys = ON")
            execSQL("INSERT INTO persons(id,name,phone,cpf,notes,createdAt,isActive) VALUES(1,'Ana',NULL,NULL,NULL,100,1)")
            execSQL(
                "INSERT INTO loans(id,personId,originalPrincipalCents,interestType,fixedInterestCents,interestRateBps,frequency," +
                    "customPeriodDays,startDate,dueDate,notes,status,createdAt) VALUES(1,1,100000,'FIXED',10000,NULL,'MONTHLY',NULL," +
                    "'2026-11-01','2026-12-01',NULL,'ACTIVE',100)"
            )
            close()
        }

        val db = helper.runMigrationsAndValidate(dbName3To4, 4, true, Migrations.MIGRATION_3_4)
        db.query("SELECT chargeModel, installmentCount FROM loans WHERE id = 1").use {
            assertTrue(it.moveToFirst())
            assertEquals("PER_PERIOD", it.getString(0))
            assertTrue(it.isNull(1))
        }
        db.close()
    }

    @Test
    fun migrate2To3_preservesAllDataAndAllowsAuditSetNullOnPersonDelete() {
        helper.createDatabase(dbName2To3, 2).apply {
            execSQL("PRAGMA foreign_keys = ON")
            IntegrityTriggers.ALL.forEach { execSQL(it) }
            execSQL("INSERT INTO persons(id,name,phone,cpf,notes,createdAt) VALUES(1,'Ana','11999991111','12345678901','Vip',100)")
            execSQL("INSERT INTO persons(id,name,phone,cpf,notes,createdAt) VALUES(2,'Carlos','11988882222',NULL,'Sem emprestimo',200)")
            execSQL(
                "INSERT INTO loans(id,personId,originalPrincipalCents,interestType,fixedInterestCents,interestRateBps,frequency," +
                    "customPeriodDays,startDate,dueDate,notes,status,createdAt) VALUES(1,1,100000,'FIXED',10000,NULL,'MONTHLY',NULL," +
                    "'2026-11-01','2026-12-01','nota','ACTIVE',100)"
            )
            execSQL(
                "INSERT INTO agreements(id,loanId,mode,principalInstallmentCents,freeAmountCents,anchorDueDate,anchorIndex,createdAt,supersededAt) " +
                    "VALUES(1,1,'INTEREST_ONLY',NULL,NULL,'2026-12-01',0,100,NULL)"
            )
            execSQL(
                "INSERT INTO interest_periods(id,loanId,periodStart,periodEnd,dueDate,principalBaseCents,interestExpectedCents," +
                    "interestPaidCents,status,createdAt) VALUES(1,1,'2026-11-01','2026-12-01','2026-12-01',100000,10000,10000,'PAID',100)"
            )
            execSQL(
                "INSERT INTO commitments(periodId,loanId,agreementId,mode,calculatedInterestCents,agreedPrincipalCents,expectedPrincipalCents,paidPrincipalCents,createdAt) " +
                    "VALUES(1,1,1,'INTEREST_ONLY',10000,0,0,0,100)"
            )
            execSQL("INSERT INTO payments(id,loanId,totalAmountCents,paymentDate,notes,status,createdAt) VALUES(1,1,10000,1000,NULL,'RECEIVED',100)")
            execSQL("INSERT INTO payments(id,loanId,totalAmountCents,paymentDate,notes,status,createdAt) VALUES(2,1,5000,2000,NULL,'REVERSED',110)")
            execSQL("INSERT INTO payment_allocations(id,paymentId,interestPeriodId,allocationType,amountCents) VALUES(1,1,1,'INTEREST',10000)")
            execSQL("INSERT INTO payment_allocations(id,paymentId,interestPeriodId,allocationType,amountCents) VALUES(2,2,NULL,'PRINCIPAL',5000)")
            execSQL(
                "INSERT INTO renegotiations(id,loanId,previousDueDate,newDueDate,previousInterestType,previousFixedInterestCents,previousInterestRateBps," +
                    "newInterestType,newFixedInterestCents,newInterestRateBps,reason,createdAt) " +
                    "VALUES(1,1,'2026-12-01','2026-12-15','FIXED',10000,NULL,'FIXED',10000,NULL,'Prazo',120)"
            )
            execSQL("INSERT INTO audit_logs(id,loanId,personId,entityType,entityId,operation,oldValue,newValue,createdAt) VALUES(10,1,1,'LOAN',1,'LOAN_CREATE',NULL,'{\"principalCents\":100000}',100)")
            execSQL("INSERT INTO audit_logs(id,loanId,personId,entityType,entityId,operation,oldValue,newValue,createdAt) VALUES(20,NULL,2,'PERSON',2,'CREATE',NULL,'{\"name\":\"Carlos\"}',200)")
            execSQL("INSERT INTO settings(key,value) VALUES('theme','dark')")
            close()
        }

        val db = helper.runMigrationsAndValidate(dbName2To3, 3, true, Migrations.MIGRATION_2_3)
        db.execSQL("PRAGMA foreign_keys = ON")
        IntegrityTriggers.ALL.forEach { db.execSQL(it) }

        // Todos os registros existentes permanecem intactos e clientes recebem isActive = 1
        db.query("SELECT id, name, phone, cpf, notes, isActive FROM persons ORDER BY id").use {
            assertTrue(it.moveToFirst())
            assertEquals(1L, it.getLong(0))
            assertEquals("Ana", it.getString(1))
            assertEquals("11999991111", it.getString(2))
            assertEquals("12345678901", it.getString(3))
            assertEquals("Vip", it.getString(4))
            assertEquals(1, it.getInt(5))

            assertTrue(it.moveToNext())
            assertEquals(2L, it.getLong(0))
            assertEquals("Carlos", it.getString(1))
            assertEquals(1, it.getInt(5))
        }
        db.query("SELECT COUNT(*) FROM payments").use { it.moveToFirst(); assertEquals(2, it.getInt(0)) }
        db.query("SELECT COUNT(*) FROM payment_allocations").use { it.moveToFirst(); assertEquals(2, it.getInt(0)) }
        db.query("SELECT COUNT(*) FROM renegotiations").use { it.moveToFirst(); assertEquals(1, it.getInt(0)) }
        db.query("SELECT COUNT(*) FROM audit_logs").use { it.moveToFirst(); assertEquals(2, it.getInt(0)) }

        // FK RESTRICT em loans continua bloqueando exclusão de cliente com empréstimo
        try {
            db.execSQL("DELETE FROM persons WHERE id = 1")
            fail("Deveria bloquear exclusão de cliente com empréstimo")
        } catch (_: SQLiteConstraintException) {
            // esperado
        }

        // Exclusão de cliente sem empréstimos funciona e desvincula personId (SET NULL) em audit_logs sem apagar histórico
        db.execSQL("DELETE FROM persons WHERE id = 2")
        db.query("SELECT id, personId, entityType, entityId, operation, newValue FROM audit_logs WHERE id = 20").use {
            assertTrue(it.moveToFirst())
            assertEquals(20L, it.getLong(0))
            assertTrue(it.isNull(1))
            assertEquals("PERSON", it.getString(2))
            assertEquals(2L, it.getLong(3))
            assertEquals("CREATE", it.getString(4))
            assertEquals("{\"name\":\"Carlos\"}", it.getString(5))
        }
        db.close()
    }
}
