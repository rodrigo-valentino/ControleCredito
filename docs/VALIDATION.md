# Relatório de validação — Fase 3 (revisão)

Data: 26/11/2026. Ambiente de validação: JDK 21, kotlinc 2.0.21, SQLite (Python 3.12), Gradle 8.9.
**Sem Android SDK e sem acesso ao Maven do Google** — veja a seção 5.

## 1. Testes unitários — 118 executados, 118 aprovados, 0 falhas
| Arquivo | Testes | Cobre |
|---|---|---|
| ReceiptModesTest | 22 | agenda por modalidade (somente juros, somente principal, juros + principal, livre), pagamento parcial só com saldo pendente, próximo compromisso após quitação, principal não somado, estorno, renegociação (preserva histórico, nunca abaixo do recebido, empréstimo sem compromisso), rollback |
| FinanceEngineTest | 15 | juros fixo/percentual, vencimentos 28/29/30/31 dias, alocação de pagamentos |
| PaymentProcessorTest | 14 | juros, principal, estorno, quitação, juros R$ 0,00, auditoria old/new, rollback |
| ReminderPlannerTest | 10 | 30/15/7 dias, no dia, cobrança após atraso (+1/+7), idempotência, estorno, remarcação |
| ReminderServiceTest | 9 | sincronização, envio, permissão negada, quitação cancela, renegociação reagenda, cobrança enquanto em aberto |
| CalendarEngineTest | 8 | dia, semana, mês, lista; mesma pessoa/mesmo dia com valores por modalidade |
| ReportBuilderTest | 8 | previsto × vencido × recebido × emprestado × em aberto, evolução mensal, extrato, relatório individual |
| LoanValidatorTest | 6 | validações, juros 0, limites |
| OverflowAndAuditTest | 5 | multiplicação sem estouro, JSON de auditoria, máscara de CPF |
| AuditHistoryTest | 5 | categorias do histórico (empréstimos, pagamentos, juros, principal, estornos, vencimentos, renegociações) |
| ReportPeriodTest | 4 | Hoje, 7, 15 dias, mês atual/anterior (bissexto, virada de ano), personalizado |
| InputParserTest / LoanFormParserTest / RenegotiationFormParserTest | 12 | entradas e formulários |

Testes de integração (motor + livro-caixa em memória com rollback): agenda, renegociação, lembretes e relatórios.
Executados com um mini-JUnit (`tools/validation/shim`); o mesmo código roda com JUnit real em `./gradlew test`.

## 2. SQL real (SQLite) — consultas `@Query` extraídas do código dos DAOs
Banco preenchido pelo próprio motor com 7 empréstimos (todas as modalidades, renegociação, estorno, juros 0, quitado).
- Agenda (`CalendarDao`) **igual** à agenda calculada pelo motor (5 recebimentos); lista de empréstimos (modalidade, próximo recebimento, principal restante) confere.
- Relatório geral por período (mês, dia, janeiro, vazio): emprestado, recebido (juros/principal/total, estorno fora), evolução mensal; posição atual independente do filtro.
- Relatório individual, extrato e histórico de auditoria da pessoa (ordem e conteúdo).
- `validate_sql.py`: **todas as asserções passaram.**

## 3. Migração 1 → 2 e integridade (SQLite)
- Dados legados (3 pessoas, 3 empréstimos, período cancelado, pagamento estornado, empréstimo sem juros, quitado, lembrete, configuração):
  hash de cada tabela antiga idêntico após a migração; `PRAGMA foreign_key_check` vazio; `integrity_check` ok;
  agenda pós-migração idêntica à da versão 1; 1 acordo por empréstimo; todo período com compromisso.
- Gatilhos: auditoria/alocações/renegociações imutáveis, pagamentos sem DELETE e só `status` muda, valores ≤ 0 rejeitados, FK RESTRICT ativa; gatilhos idempotentes.

## 4. Outras verificações
- **Gradle Wrapper** completo (`gradlew`, `gradlew.bat`, `gradle-wrapper.jar`, properties com SHA-256 do Gradle 8.9): gerado pelo Gradle 8.9 e **executado** (`./gradlew --version` → Gradle 8.9, usando a distribuição baixada do GitHub).
- **Checagem de tipos com stubs** (Room, Hilt, coroutines) da camada de dados, repositórios, DI, migração, domínio e ViewModels: sem erros.

## 5. NÃO validado — compilação Android
**A compilação do app Android NÃO foi validada.** O ambiente não alcança dl.google.com/maven.google.com (AGP, Room/KSP, Hilt, Compose, WorkManager).
Sem validação real: telas Compose, `Application`/`MainActivity`, notificações/WorkManager, geração do schema Room, `MigrationTest` instrumentado, execução em aparelho.
Para validar: `./gradlew test assembleDebug` no Android Studio, ou o workflow `.github/workflows/android.yml` (GitHub Actions). Envie qualquer erro de build.

## 6. Pendências conhecidas
- `app/schemas/*.json` (esquemas exportados do Room) não puderam ser gerados aqui — ver `app/schemas/README.md`.
- Alterar o juros pela tela de renegociação não está exposto (o motor suporta `newInterest`).
