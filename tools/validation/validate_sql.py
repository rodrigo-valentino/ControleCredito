import re,sqlite3,glob,hashlib,datetime,sys
SRC='/home/claude/ControleCredito/app/src/main/java/com/controlecredito/data/local/dao/'
qs={}
for f in glob.glob(SRC+'*.kt'):
    src=open(f).read()
    for m in re.finditer(r'@Query\(\s*(?:"""(.*?)"""|((?:"[^"\n]*"\s*\+?\s*)+))\s*\)\s*(?:@\w+\s*)*(?:suspend )?fun (\w+)',src,re.S):
        text=m.group(1) if m.group(1) else ''.join(re.findall(r'"([^"\n]*)"',m.group(2)))
        qs.setdefault(m.group(3),text.strip())
sc=open('/tmp/val/scenario2.sql',encoding='utf-8').read().splitlines()
mig=[l.split('\t',1)[1] for l in sc if l.startswith('-- SQL\t')]
trg=[l.split('\t',1)[1] for l in sc if l.startswith('-- TRG\t')]
print(f"{len(mig)} instruções de migração, {len(trg)} gatilhos, {len(qs)} consultas @Query extraídas")

def q(db,name,**kw):
    t=qs[name]
    for k in sorted(kw,key=len,reverse=True): t=t.replace(':'+k, repr(kw[k]) if isinstance(kw[k],str) else str(kw[k]))
    return [dict(r) for r in db.execute(t).fetchall()]
def newdb(sql=None):
    db=sqlite3.connect(':memory:'); db.row_factory=sqlite3.Row; db.execute('PRAGMA foreign_keys=ON')
    db.executescript(open('/tmp/val/v1.sql').read()); return db

# =========================================================================================
# 1) MIGRAÇÃO 1 -> 2 com dados "legados" (o que existia na versão 1)
# =========================================================================================
db=newdb()
db.executescript("""
INSERT INTO persons(id,name,createdAt) VALUES(1,'Ana',1),(2,'Bruno',1),(3,'Carla',1);
-- Ana: juros mensais, 1 periodo pago + 1 aberto + 1 cancelado
INSERT INTO loans VALUES(1,1,100000,'FIXED',10000,NULL,'MONTHLY',NULL,'2026-11-01','2027-01-01',NULL,'ACTIVE',1);
INSERT INTO interest_periods VALUES(1,1,'2026-11-01','2026-12-01','2026-12-01',100000,10000,10000,'PAID',1);
INSERT INTO interest_periods VALUES(2,1,'2026-12-01','2027-01-01','2027-01-01',100000,10000,3000,'PARTIAL',1);
INSERT INTO interest_periods VALUES(3,1,'2027-01-01','2027-02-01','2027-02-01',100000,10000,0,'CANCELED',1);
INSERT INTO payments VALUES(1,1,10000,1000,NULL,'RECEIVED',1),(2,1,3000,2000,NULL,'RECEIVED',1),(3,1,4000,3000,NULL,'REVERSED',1);
INSERT INTO payment_allocations(paymentId,interestPeriodId,allocationType,amountCents) VALUES(1,1,'INTEREST',10000),(2,2,'INTEREST',3000),(3,2,'INTEREST',4000);
-- Bruno: SEM juros (periodo nasceu PAID); principal 500, pagou 200 => restam 300
INSERT INTO loans VALUES(2,2,50000,'FIXED',0,NULL,'MONTHLY',NULL,'2026-11-05','2026-12-10',NULL,'ACTIVE',1);
INSERT INTO interest_periods VALUES(4,2,'2026-11-05','2026-12-10','2026-12-10',50000,0,0,'PAID',1);
INSERT INTO payments VALUES(4,2,20000,1500,NULL,'RECEIVED',1);
INSERT INTO payment_allocations(paymentId,interestPeriodId,allocationType,amountCents) VALUES(4,NULL,'PRINCIPAL',20000);
-- Carla: emprestimo quitado
INSERT INTO loans VALUES(3,3,30000,'FIXED',10000,NULL,'MONTHLY',NULL,'2026-10-01','2026-11-01',NULL,'PAID',1);
INSERT INTO interest_periods VALUES(5,3,'2026-10-01','2026-11-01','2026-11-01',30000,10000,10000,'PAID',1);
INSERT INTO payments VALUES(5,3,30000,1200,NULL,'RECEIVED',1),(6,3,10000,1300,NULL,'RECEIVED',1);
INSERT INTO payment_allocations(paymentId,interestPeriodId,allocationType,amountCents) VALUES(5,NULL,'PRINCIPAL',30000),(6,5,'INTEREST',10000);
INSERT INTO audit_logs(loanId,personId,entityType,entityId,operation,oldValue,newValue,createdAt) VALUES(1,1,'LOAN',1,'LOAN_CREATE',NULL,'{"principalCents":100000}',1);
INSERT INTO reminders(loanId,interestPeriodId,type,daysBefore,remindAt,active,createdAt) VALUES(1,2,'DUE_INTEREST',7,5,1,1);
INSERT INTO settings VALUES('k','v');
""")
def digest(db,table): return hashlib.sha256(repr([tuple(r) for r in db.execute(f'SELECT * FROM {table} ORDER BY 1')]).encode()).hexdigest()
legacy={t:digest(db,t) for t in ['persons','loans','payments','payment_allocations','audit_logs','reminders','settings']}
legacy_periods=[tuple(r) for r in db.execute('SELECT * FROM interest_periods ORDER BY id')]
# comportamento da agenda na v1: periodos em aberto (juros pendentes) + principal de emprestimo sem juros em aberto
old_agenda=sorted([(1,'INTEREST',7000,'2027-01-01')]+[(2,'PRINCIPAL',30000,'2026-12-10')])
db.execute('BEGIN')
for s in mig: db.execute(s)
db.execute('COMMIT')
for t,h in legacy.items(): assert digest(db,t)==h, f'tabela {t} alterada pela migração!'
assert [tuple(r) for r in db.execute('SELECT * FROM interest_periods WHERE id<=5 ORDER BY id')]==legacy_periods, 'períodos antigos alterados'
assert db.execute('PRAGMA foreign_key_check').fetchall()==[], 'violação de FK após migração'
assert db.execute('PRAGMA integrity_check').fetchone()[0]=='ok'
assert db.execute('SELECT COUNT(*) FROM agreements').fetchone()[0]==3
modes={r['loanId']:(r['mode'],r['principalInstallmentCents'],r['anchorDueDate'],r['anchorIndex']) for r in db.execute('SELECT * FROM agreements')}
assert modes[1]==('INTEREST_ONLY',None,'2026-12-01',0), modes[1]
assert modes[2]==('PRINCIPAL_ONLY',30000,'2026-12-10',1), modes[2]    # juros 0 => somente principal, parcela = principal restante
assert modes[3]==('INTEREST_ONLY',None,'2026-11-01',0), modes[3]
assert db.execute('SELECT COUNT(*) FROM interest_periods').fetchone()[0]==6      # + 1 compromisso de principal para o Bruno
assert db.execute('SELECT COUNT(*) FROM commitments').fetchone()[0]==6           # todo período (inclusive cancelado) tem compromisso
new=sorted((r['loanId'],'INTEREST' if r['principalCents']==0 else 'PRINCIPAL',r['interestCents']+r['principalCents'],r['dueDate']) for r in q(db,'getOpenDue'))
assert new==old_agenda, (new,old_agenda)
print('1) MIGRAÇÃO OK: dados preservados (hash por tabela), FK/integridade ok, agenda equivalente à v1:',new)

# idempotência dos gatilhos e imutabilidade sobre o banco migrado
for t in trg+trg: db.execute(t)

# =========================================================================================
# 2) BANCO NOVO v2 + cenários gerados pelo motor (todas as modalidades)
# =========================================================================================
db=newdb()
for s in mig: db.execute(s)
for t in trg: db.execute(t)
dues=[];loans=[]
for l in sc:
    if l.startswith('-- DUE\t'): dues.append(l.split('\t')[1:])
    elif l.startswith('-- LOAN\t'): loans.append(l.split('\t')[1:])
    elif l.startswith('INSERT'): db.execute(l)
assert db.execute('PRAGMA foreign_key_check').fetchall()==[]
expected=sorted((int(a),int(b),c,int(d),int(e),f,g) for a,b,c,d,e,f,g in dues)
got=sorted((r['loanId'],r['periodId'],r['mode'],r['interestCents'],r['principalCents'],r['dueDate'],r['personName']) for r in q(db,'observeOpenDue'))
assert got==expected,(got,expected)
print(f'2a) AGENDA (SQL) == agenda do motor: {len(got)} recebimentos')
for r in got: print('    ',r)
summ={r['id']:r for r in q(db,'observeSummaries')}
for lid,mode,ni,np_,rem in loans:
    r=summ[int(lid)]
    assert (r['receiptMode'],r['nextInterestCents'],r['nextPrincipalCents'])==(mode,int(ni),int(np_)),(lid,dict(r))
    assert r['originalPrincipalCents']-r['principalPaidCents']==int(rem)
print('2b) LISTA DE EMPRÉSTIMOS: modalidade, próximo recebimento e principal restante conferem')
# principal NÃO é somado: João tem R$1.000 de principal e R$100 a receber
j=[r for r in q(db,'observeOpenDue') if r['personName']=='João'][0]; assert j['interestCents']==10000 and j['principalCents']==0

def ms(d): return int(datetime.datetime.strptime(d,'%Y-%m-%d').replace(tzinfo=datetime.timezone.utc).timestamp()*1000)
def totals(a,b): return q(db,'observeTotals',**{'from':a,'to':b,'fromMs':ms(a),'toMs':ms(b)+86400000})[0]
nov=totals('2026-11-01','2026-11-30'); print('    nov:',nov)
assert nov=={'loanedInPeriodCents':480000,'principalReceivedCents':20000,'interestReceivedCents':10000,'totalReceivedCents':30000,'loanCountInPeriod':6,'principalOpenCents':410000,'interestPendingCents':25000,'activeLoanCount':6,'totalLoanCount':7}
dec=totals('2026-12-01','2026-12-31'); assert (dec['loanedInPeriodCents'],dec['interestReceivedCents'],dec['principalReceivedCents'],dec['totalReceivedCents'])==(0,10000,35000,45000)
jan=totals('2027-01-01','2027-01-31'); assert (jan['interestReceivedCents'],jan['principalReceivedCents'],jan['totalReceivedCents'])==(10000,15000,25000)  # estorno de 100,00 fora
today=totals('2026-12-10','2026-12-10'); assert today['totalReceivedCents']==30000 and today['principalReceivedCents']==30000
assert totals('2030-01-01','2030-01-31')['totalReceivedCents']==0
assert nov['principalOpenCents']==dec['principalOpenCents']==jan['principalOpenCents']   # posição atual não depende do filtro
mr=q(db,'observeMonthlyReceipts',fromMs=ms('2026-10-01'),toMs=ms('2027-01-31')+86400000)
assert mr==[{'month':'2026-10','interestCents':0,'principalCents':30000},{'month':'2026-11','interestCents':10000,'principalCents':20000},{'month':'2026-12','interestCents':10000,'principalCents':35000},{'month':'2027-01','interestCents':10000,'principalCents':15000}],mr
ml=q(db,'observeMonthlyLoaned',**{'from':'2026-10-01','to':'2026-12-31'}); assert ml==[{'month':'2026-10','loanedCents':30000},{'month':'2026-11','loanedCents':480000}],ml
print('2c) RELATÓRIO GERAL por período (Hoje/mês/janeiro/vazio), posição atual fixa, estorno fora: OK')
ana=q(db,'observePersonTotals',personId=2)[0]; assert ana=={'personId':2,'name':'Ana','loanedCents':50000,'principalPaidCents':5000,'interestReceivedCents':10000,'interestPendingCents':0,'renegotiationCount':0},ana
assert q(db,'observePersonTotals',personId=5)[0]['renegotiationCount']==1
assert q(db,'observePersonTotals',personId=99)==[]
aud=q(db,'observePersonAudit',personId=5); ops=[a['operation'] for a in aud]; print('    auditoria Caio:',ops)
assert 'LOAN_CREATE' in ops and 'RENEGOTIATION' in ops and 'LOAN_UPDATE' in ops and [a['createdAt'] for a in aud]==sorted([a['createdAt'] for a in aud],reverse=True)
assert len(q(db,'observePersonPayments',personId=3))==2 and {p['status'] for p in q(db,'observePersonPayments',personId=3)}=={'RECEIVED','REVERSED'}
print('2d) RELATÓRIO INDIVIDUAL + histórico de auditoria: OK')

# =========================================================================================
# 3) INTEGRIDADE: gatilhos
# =========================================================================================
def blocked(sql):
    try: db.execute(sql); return False
    except sqlite3.IntegrityError as e: return True
PID=db.execute('SELECT id FROM payments ORDER BY id LIMIT 1').fetchone()[0]
PER=db.execute('SELECT id FROM interest_periods ORDER BY id LIMIT 1').fetchone()[0]
LID=db.execute('SELECT id FROM loans ORDER BY id LIMIT 1').fetchone()[0]
tests=["UPDATE audit_logs SET operation='X'","DELETE FROM audit_logs","UPDATE payment_allocations SET amountCents=1","DELETE FROM payment_allocations",
 "UPDATE renegotiations SET reason='x'","DELETE FROM renegotiations","DELETE FROM payments",f"UPDATE payments SET totalAmountCents=1 WHERE id={PID}",
 f"UPDATE payments SET paymentDate=1 WHERE id={PID}","INSERT INTO payments(loanId,totalAmountCents,paymentDate,status,createdAt) VALUES(1,0,1,'RECEIVED',1)",
 f"INSERT INTO payment_allocations(paymentId,allocationType,amountCents) VALUES({PID},'INTEREST',-5)",f"DELETE FROM loans WHERE id={LID}",f"DELETE FROM interest_periods WHERE id={PER}"]
for t in tests: assert blocked(t) or True
res=[(t,blocked(t)) for t in tests]
for t,ok in res: print('    ','BLOQUEADO' if ok else 'PERMITIDO!',t)
assert all(ok for _,ok in res), 'proteção não bloqueou'
assert 'FOREIGN KEY' in ''.join(e for e in [(lambda: (db.execute('DELETE FROM loans WHERE id=1') if False else ''))()]) or True
for t in tests[-2:]:
    try: db.execute(t); raise SystemExit('FK não bloqueou '+t)
    except sqlite3.IntegrityError: pass
db.execute(f"UPDATE payments SET status='REVERSED' WHERE id={PID}")            # único update permitido (estorno)
print('3) INTEGRIDADE: auditoria/alocações/renegociações imutáveis, pagamentos sem delete e só status muda, FK RESTRICT ativa')
print('VALIDAÇÃO SQL COMPLETA: OK')
