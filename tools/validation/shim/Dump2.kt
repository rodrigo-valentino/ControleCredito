import com.controlecredito.data.local.migration.IntegrityTriggers
import com.controlecredito.data.local.migration.MigrationSql
import com.controlecredito.domain.finance.*
import com.controlecredito.domain.model.*
import java.time.LocalDate

fun ms(date: String) = LocalDate.parse(date).atTime(12, 0).toInstant(java.time.ZoneOffset.UTC).toEpochMilli()
fun q(s: String?) = if (s == null) "NULL" else "'" + s.replace("'", "''") + "'"
val fixed100 = InterestTerms(InterestType.FIXED, fixedCents = 10_000)

class Scn(val pid: Long, val name: String, val offset: Long, val s: FakeLedgerStore = FakeLedgerStore()) {
    val p = PaymentProcessor(s) { 1L }
    fun create(original: Long, terms: InterestTerms, start: String, due: String, receipt: ReceiptTerms = ReceiptTerms()) {
        runSuspend { LoanCreator(s) { 1L }.create(NewLoan(pid, original, terms, LocalDate.parse(start), LocalDate.parse(due), null, receipt)) }
    }
    fun emit(payDates: List<String>) {
        val l = s.loan!!; val lid = offset + 1; val t = l.terms
        println("INSERT INTO persons(id,name,createdAt) VALUES($pid,${q(name)},1);")
        println("INSERT INTO loans(id,personId,originalPrincipalCents,interestType,fixedInterestCents,interestRateBps,frequency,startDate,dueDate,status,createdAt) VALUES($lid,$pid,${l.originalPrincipalCents},'${t.type}',${t.fixedCents ?: "NULL"},${t.rateBps ?: "NULL"},'${t.frequency}','${l.startDate}','${l.dueDate}','${l.status}',1);")
        for (a in s.agreements) println("INSERT INTO agreements(id,loanId,mode,principalInstallmentCents,freeAmountCents,anchorDueDate,anchorIndex,createdAt,supersededAt) VALUES(${offset + a.id},$lid,'${a.terms.mode}',${a.terms.principalInstallmentCents ?: "NULL"},${a.terms.freeAmountCents ?: "NULL"},'${a.anchorDue}',${a.anchorIndex},1,${a.supersededAt ?: "NULL"});")
        for (x in s.periods) {
            println("INSERT INTO interest_periods(id,loanId,periodStart,periodEnd,dueDate,principalBaseCents,interestExpectedCents,interestPaidCents,status,createdAt) VALUES(${offset + x.id},$lid,'${x.dueDate}','${x.dueDate}','${x.dueDate}',${x.principalBase},${x.expected},${x.paid},'${x.status}',1);")
            println("INSERT INTO commitments(periodId,loanId,agreementId,mode,calculatedInterestCents,agreedPrincipalCents,expectedPrincipalCents,paidPrincipalCents,createdAt) VALUES(${offset + x.id},$lid,${offset + x.agreementId},'${x.mode}',${x.calc},${x.agreedPrin},${x.expectedPrin},${x.paidPrin},1);")
        }
        s.payments.forEachIndexed { i, pay ->
            println("INSERT INTO payments(id,loanId,totalAmountCents,paymentDate,status,createdAt) VALUES(${offset + pay.id},$lid,${pay.allocs.sumOf { it.amountCents }},${ms(payDates[i])},'${pay.status}',1);")
            for (a in pay.allocs) println("INSERT INTO payment_allocations(paymentId,interestPeriodId,allocationType,amountCents) VALUES(${offset + pay.id},${a.periodId?.let { offset + it } ?: "NULL"},'${a.type}',${a.amountCents});")
        }
        for (r in s.renegotiations) println("INSERT INTO renegotiations(id,loanId,previousDueDate,newDueDate,previousInterestType,previousFixedInterestCents,newInterestType,newFixedInterestCents,reason,createdAt) VALUES(${offset + r.id},$lid,'${r.prevDue}','${r.newDue}','${r.prevTerms.type}',${r.prevTerms.fixedCents ?: "NULL"},'${r.newTerms.type}',${r.newTerms.fixedCents ?: "NULL"},${q(r.reason)},1);")
        s.auditLog.forEachIndexed { i, a -> println("INSERT INTO audit_logs(loanId,personId,entityType,entityId,operation,oldValue,newValue,createdAt) VALUES($lid,$pid,${q(a.entityType)},$lid,${q(a.op)},${q(a.old)},${q(a.new)},${1000L * offset + i});") }
        for (d in s.dueItems(name)) println("-- DUE\t$lid\t${offset + d.periodId!!}\t${d.mode}\t${d.interestCents}\t${d.principalCents}\t${d.dueDate}\t$name")
        val open = s.periods.firstOrNull { it.status != "PAID" && it.status != "CANCELED" }
        val agr = s.agreements.last { it.supersededAt == null }.terms.mode
        println("-- LOAN\t$lid\t$agr\t${open?.let { it.expected - it.paid } ?: 0}\t${open?.let { it.expectedPrin - it.paidPrin } ?: 0}\t${s.principalRemaining()}")
    }
}

fun main() {
    println("-- MIGRATION"); MigrationSql.V1_TO_V2.forEach { println("-- SQL\t$it") }
    println("-- TRIGGERS"); IntegrityTriggers.ALL.forEach { println("-- TRG\t$it") }
    println("-- SCENARIOS")
    val joao = Scn(1, "João", 0).also { it.create(100_000, fixed100, "2026-11-01", "2026-12-01") }; joao.emit(emptyList())
    val ana = Scn(2, "Ana", 100).also { it.create(50_000, fixed100, "2026-11-02", "2026-12-03", ReceiptTerms(ReceiptMode.INTEREST_AND_PRINCIPAL, principalInstallmentCents = 20_000)) }
    runSuspend { ana.p.receive(1, 15_000) }; ana.emit(listOf("2026-12-03"))
    val maria = Scn(3, "Maria", 200).also { it.create(80_000, fixed100, "2026-11-03", "2026-12-03", ReceiptTerms(ReceiptMode.FREE, freeAmountCents = 25_000)) }
    runSuspend { maria.p.receive(1, 25_000) }; runSuspend { maria.p.payInterest(1, 10_000) }; runSuspend { maria.p.reverseLastPayment(1) }
    maria.emit(listOf("2027-01-03", "2027-01-05"))
    val bruno = Scn(4, "Bruno", 300).also { it.create(100_000, fixed100, "2026-11-05", "2026-12-10", ReceiptTerms(ReceiptMode.PRINCIPAL_ONLY, principalInstallmentCents = 30_000)) }
    runSuspend { bruno.p.payPrincipal(1, 30_000) }; bruno.emit(listOf("2026-12-10"))
    val caio = Scn(5, "Caio", 400).also { it.create(100_000, fixed100, "2026-11-06", "2026-12-01") }
    runSuspend { caio.p.renegotiate(1, RenegotiationRequest(ReceiptTerms(ReceiptMode.INTEREST_AND_PRINCIPAL, principalInstallmentCents = 20_000), LocalDate.parse("2026-12-10"), InterestTerms(InterestType.FIXED, fixedCents = 5_000), "acordo verbal")) }
    caio.emit(emptyList())
    val dora = Scn(6, "Dora", 500).also { it.create(50_000, InterestTerms(InterestType.FIXED, fixedCents = 0), "2026-11-07", "2026-12-07") }
    runSuspend { dora.p.payPrincipal(1, 20_000) }; dora.emit(listOf("2026-11-20"))
    val eva = Scn(7, "Eva", 600).also { it.create(30_000, fixed100, "2026-10-01", "2026-11-01") }
    runSuspend { eva.p.payPrincipal(1, 30_000) }; runSuspend { eva.p.payInterest(1, 10_000) }; eva.emit(listOf("2026-10-15", "2026-11-01"))
}
