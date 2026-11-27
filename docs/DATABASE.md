# Banco de dados (Room / SQLite)

## Versões
| Versão | Conteúdo |
|---|---|
| 1 | persons, loans, interest_periods, payments, payment_allocations, reminders, renegotiations, audit_logs, settings (base: ZIP da Fase 3 anterior) |
| 2 | + `agreements` (acordo/modalidade de recebimento) e `commitments` (compromisso 1:1 com o período de juros) |

> Instalações criadas por ZIPs **anteriores** à Fase 3 anterior têm uma tabela `reminders` com formato diferente na versão 1
> e não são cobertas pela migração: desinstale o app (ou exporte os dados) antes de atualizar.

## Modelo da agenda de recebimentos
- `interest_periods` guarda os JUROS combinados/recebidos do vencimento (`interestExpectedCents`, `interestPaidCents`).
- `commitments` guarda o PRINCIPAL combinado/recebido do mesmo vencimento e a modalidade
  (SOMENTE JUROS, SOMENTE PRINCIPAL, JUROS + PRINCIPAL, LIVRE NEGOCIAÇÃO).
- Valor previsto na agenda = juros pendentes + principal combinado pendente. O saldo total da dívida nunca entra.
- `agreements`: um acordo vigente por empréstimo; renegociar cria outro e marca o anterior (`supersededAt`). Nada é apagado.

## Estratégia de migração
1. Toda mudança de schema = nova `version`, uma `Migration(n, n+1)` em `data/local/migration/` e teste de migração.
2. Nunca usar `fallbackToDestructiveMigration`.
3. Migrações só adicionam tabelas/colunas e fazem backfill; tabelas financeiras não são recriadas.
4. O SQL fica em `MigrationSql.kt` (sem dependências do Android) para ser validado fora do dispositivo.
5. Versionar `app/schemas/*.json` e rodar `MigrationTest` (instrumentado) no CI com emulador.

### Migração 1 → 2 (backfill)
- Cada empréstimo recebe um acordo: SOMENTE JUROS (como era) ou, se estava ativo sem período de juros em aberto
  (juros R$ 0,00), SOMENTE PRINCIPAL com parcela = principal restante e um compromisso na data do empréstimo
  (a agenda continua mostrando o que mostrava na v1).
- Todo período (inclusive cancelado) recebe um compromisso. Dados de pessoas, empréstimos, pagamentos, alocações,
  auditoria, lembretes e configurações permanecem idênticos (verificado por hash por tabela).

## Integridade das movimentações financeiras
- Chaves estrangeiras `RESTRICT` e `PRAGMA foreign_keys=ON` a cada abertura.
- Gatilhos (`IntegrityTriggers`, criados com IF NOT EXISTS a cada abertura): `audit_logs`, `payment_allocations` e
  `renegotiations` imutáveis; `payments` nunca apagados e só o `status` muda (estorno); valores de pagamento/alocação > 0.
- Todas as operações financeiras rodam em transação Room e conferem soma das alocações = valor do pagamento.
- Atenção (Fase 4): um restore de backup que recrie tabelas precisa derrubar e recriar esses gatilhos dentro de transação.
