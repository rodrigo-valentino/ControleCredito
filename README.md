# ControleCredito

Aplicativo Android nativo **100% offline** para gestão de crédito pessoal, empréstimos, recebimentos, agenda financeira, notificações e relatórios com auditoria imutável.

---

## Sumário

- [Visão Geral](#visão-geral)
- [Principais Funcionalidades](#principais-funcionalidades)
- [Regras Financeiras e Integridade](#regras-financeiras-e-integridade)
- [Arquitetura e Tecnologias](#arquitetura-e-tecnologias)
- [Estrutura do Projeto](#estrutura-do-projeto)
- [Banco de Dados e Migrações (Room / SQLite)](#banco-de-dados-e-migrações-room--sqlite)
- [Pré-requisitos e Execução](#pré-requisitos-e-execução)
- [Testes e Validação](#testes-e-validação)
- [Documentação Complementar](#documentação-complementar)
- [Roadmap](#roadmap)

---

## Visão Geral

O **ControleCredito** foi projetado com foco em **confiabilidade contábil e simplicidade de uso**:

- **Offline-first**: todos os dados residem localmente em SQLite (via Room), sem dependência de servidores externos.
- **Precisão monetária**: todos os valores monetários são armazenados e calculados em **centavos (`Long`)** e taxas em **basis points (`Int`)** usando `BigInteger`/`BigDecimal` — sem `Double` ou `Float` em cálculos financeiros.
- **Histórico não destrutivo**: pagamentos, alocações, renegociações e logs de auditoria nunca são apagados; estornos preservam o registro original e recalculam os saldos.
- **Interface moderna (Material 3)**: tema **escuro como opção principal** e tema claro disponível (persistido localmente), com identidade visual em verde esmeralda/petróleo.

---

## Principais Funcionalidades

### 1. Dashboard (Início)
- Resumo em tempo real da carteira: principal em aberto, juros pendentes, recebido no mês, previsto no mês e valores vencidos.
- Contadores de clientes ativos e empréstimos ativos.
- Lista dos próximos vencimentos combinados.
- Alternância de tema (**Escuro / Claro / Sistema**) persistida no banco (`settings`).
- Atalhos rápidos para **Adicionar crédito**, **Pessoas**, **Empréstimos**, **Calendário** e **Relatórios**.

### 2. Gestão de Pessoas (Clientes)
- Cadastro e edição de clientes (nome, telefone, CPF mascarado na auditoria e observações).
- Busca por nome ou telefone e filtro por situação (**Todos**, **Ativos**, **Inativos**).
- **Exclusão segura**: permitida apenas quando não há nenhum empréstimo vinculado (ativo, quitado, renegociado ou cancelado), com confirmação obrigatória via `AlertDialog` e preservação dos registros de auditoria (`personId` desvinculado para `NULL`).
- **Inativação e reativação**: clientes com histórico financeiro não podem ser excluídos, podendo ser inativados para impedir novos empréstimos enquanto todo o histórico (empréstimos, pagamentos, estornos, renegociações e relatórios) permanece acessível; podem ser reativados posteriormente.

### 3. Cadastro de Crédito e Simulação
- Tela dedicada **Adicionar crédito** orientada pelo seletor principal **Forma de empréstimo***:
  - **Capital inicial**: taxa/valor cobrado uma única vez sobre o crédito total e distribuído entre as parcelas.
  - **Cada parcela**: juros calculados sobre o capital inicial contratado em cada parcela (os juros previstos não reduzem automaticamente ao pagar uma parcela).
  - **Juros por período**: modelo recorrente sobre o saldo de principal em aberto, permitindo receber somente os juros mantendo o principal.
  - **Acordo personalizado**: suporte a *Somente principal*, *Juros + principal (amortização manual)* e *Livre negociação*.
- Campo bidirecional **`Juros (% | R$) ⇄ Parcela`** nos modelos parcelados:
  - Alternância rápida entre percentual (`%`) e valor fixo (`R$`).
  - Digitar juros atualiza a parcela estimada; digitar a parcela desejada calcula automaticamente a taxa/juros compatíveis na camada Domain (`LoanSimulator`).
- Periodicidade configurável (**Mensal**, **Diária** ou **Personalizada em dias**) e seletor de datas (`DatePickerDialog`).
- **Simulação automática** com parcela estimada, juros previstos, total previsto e lista expansível de datas previstas.

### 4. Gestão de Empréstimos e Pagamentos
- Listagem com filtros (**Todos**, **Ativos**, **Quitados**) e cards resumidos (`LoanSummaryCard`).
- Detalhe completo do empréstimo com:
  - Resumo de principal original, principal em aberto, juros pendentes e juros recebidos.
  - Registro de pagamento de juros, recebimento combinado e amortização do principal.
  - **Renegociação** de modalidade, valores e vencimento (criando novo acordo e marcando o anterior como substituído).
  - **Consulta de vencimentos** (períodos/compromissos previstos, pagos e situação).
  - **Histórico de pagamentos** e **estorno do último pagamento** com recálculo automático de saldos e confirmação obrigatória.

### 5. Calendário Financeiro e Lembretes
- Visualizações em **Dia**, **Semana**, **Mês** e **Lista cronológica**.
- Exibe exclusivamente o valor combinado a receber no vencimento (o saldo total de principal da dívida não se mistura ao valor previsto).
- Sincronização de notificações locais via **WorkManager** (`30`, `15`, `7` dias antes, no dia do vencimento e cobrança pós-atraso em `+1` e `+7` dias), cancelando automaticamente na quitação e reagendando na renegociação.

### 6. Relatórios e Auditoria
- **Relatório Geral**: posição atual da carteira + indicadores por período (**Hoje**, **7 dias**, **15 dias**, **Mês atual**, **Mês anterior** e **Personalizado**) com evolução mensal (emprestado × recebido).
- **Relatório Individual (Por pessoa)**: resumo financeiro completo, extrato cronológico com saldo de principal, histórico de vencimentos e **histórico de alterações (auditoria)** filtrável por categoria.

---

## Regras Financeiras e Integridade

- **Armazenamento em centavos (`Long`)**: evita erros de ponto flutuante.
- **Alocação verificada**: toda transação de pagamento valida que a soma das alocações (`payment_allocations`) é exatamente igual ao valor total do pagamento (`payments`).
- **Transações atômicas**: criação de empréstimo, pagamentos, estornos, renegociações, cadastro, inativação e exclusão de clientes executam dentro de `db.withTransaction`.
- **Chaves estrangeiras e gatilhos SQLite (`IntegrityTriggers`)**:
  - `PRAGMA foreign_keys = ON` habilitado a cada abertura do banco.
  - `RESTRICT` em todas as relações financeiras (`loans`, `interest_periods`, `commitments`, `agreements`, `payments`, `payment_allocations`, `renegotiations`, `reminders`).
  - `SET NULL` apenas em `audit_logs.personId` para preservar auditoria após exclusão de cliente sem empréstimos.
  - Gatilhos SQLite garantem imutabilidade de `audit_logs`, `payment_allocations` e `renegotiations`, impedem `DELETE` em `payments` (permitindo apenas transição de `status` para estorno) e exigem valores monetários positivos.
- **Sem `fallbackToDestructiveMigration`**: todas as evoluções de schema utilizam migrações explícitas e testadas.

---

## Arquitetura e Tecnologias

O projeto segue **Clean Architecture + MVVM** com fluxo unidirecional de estado (`StateFlow` / `UiState`):

| Camada / Área | Tecnologias e Padrões |
|---|---|
| **Linguagem** | Kotlin `2.0.21` (JVM 17) |
| **Interface (UI)** | Jetpack Compose (BOM `2024.12.01`), Material 3, Navigation Compose `2.8.5` |
| **Estado e Assincronismo** | MVVM, `UiState` por tela, Coroutines `1.9.0`, `Flow` / `StateFlow` |
| **Injeção de Dependência** | Hilt `2.52` + Hilt Navigation Compose `1.2.0` + KSP |
| **Persistência** | Room `2.6.1` (SQLite) com exportação de schemas (`app/schemas`) |
| **Agendamento Offline** | WorkManager `2.9.1` |
| **Build & SDK** | Android Gradle Plugin `8.13.2`, Gradle `8.13`, `minSdk 26`, `compileSdk 35`, `targetSdk 35` |
| **Testes** | JUnit 4, `kotlinx-coroutines-test`, `androidx.room:room-testing`, `AndroidJUnitRunner` |

---

## Estrutura do Projeto

```text
ControleCredito/
├── app/
│   ├── schemas/                             # Esquemas Room exportados (2.json, 3.json, 4.json)
│   └── src/
│       ├── main/java/com/controlecredito/
│       │   ├── core/
│       │   │   ├── common/                  # InputParser, Money (BRL), RepositoryModule (Hilt)
│       │   │   ├── database/                # AppDatabase (v4), DatabaseModule
│       │   │   └── navigation/              # AppNavigation (5 abas + rota loans/add)
│       │   ├── data/
│       │   │   ├── local/
│       │   │   │   ├── converter/           # TypeConverters (enums persistidos por nome)
│       │   │   │   ├── dao/                 # DAOs Room (Person, Loan, Payment, Calendar, Report, ...)
│       │   │   │   ├── entity/              # Entidades Room (11 tabelas)
│       │   │   │   └── migration/           # MigrationSql, Migrations (1→2, 2→3, 3→4), IntegrityTriggers
│       │   │   ├── notification/            # ReminderWorker, AndroidReminderNotifier
│       │   │   └── repository/              # Implementações de repositórios e RoomLedgerStore
│       │   ├── domain/
│       │   │   ├── audit/                   # AuditHistory, FlatJson
│       │   │   ├── calendar/                # CalendarEngine, DueItem, ReminderPlanner, ReminderService
│       │   │   ├── finance/                 # LoanCalculator, LoanSimulator, LoanValidator, LoanCreator,
│       │   │   │                            # CommitmentPlanner, PaymentAllocator, PaymentProcessor, PersonAudit
│       │   │   ├── model/                   # Person, NewLoan, LoanSummary, LoanDueItem, ReceiptTerms, ThemeMode
│       │   │   ├── report/                  # ReportBuilder, ReportPeriods, Reports
│       │   │   ├── repository/              # Interfaces de repositório
│       │   │   └── usecase/                 # Use Cases (Person, Loan, Payment, Report, Settings)
│       │   ├── feature/
│       │   │   ├── dashboard/               # DashboardScreen, DashboardViewModel, DashboardUiState
│       │   │   ├── persons/                 # PersonsScreen, PersonsViewModel, PersonsUiState
│       │   │   ├── loans/                   # LoansScreen, LoansViewModel, AddLoanScreen, AddLoanViewModel,
│       │   │   │                            # LoanDetailDialog, LoanFormParser, RenegotiationFormParser
│       │   │   ├── calendar/                # CalendarScreen, CalendarViewModel, CalendarUiState
│       │   │   └── reports/                 # ReportsScreen, ReportsViewModel, ReportsUiState
│       │   └── ui/
│       │       ├── components/              # 13 componentes compartilhados + ComponentPreviews
│       │       ├── theme/                   # ControleCreditoTheme (Dark principal + Light em verde esmeralda)
│       │       ├── MainActivity.kt
│       │       └── ThemeViewModel.kt
│       ├── test/                            # Testes unitários JVM (domínio, simulador, parsers, ViewModels)
│       └── androidTest/                     # Testes instrumentados Room (migrações, FKs e gatilhos reais)
├── docs/                                    # DATABASE.md, ROADMAP.md, VALIDATION.md
├── tools/validation/                        # Scripts auxiliares de validação SQL/domínio
└── .github/workflows/android.yml            # Pipeline CI (GitHub Actions)
```

---

## Banco de Dados e Migrações (Room / SQLite)

| Versão | Evolução | Migração |
|---|---|---|
| **v1** | Base inicial: `persons`, `loans`, `interest_periods`, `payments`, `payment_allocations`, `reminders`, `renegotiations`, `audit_logs`, `settings`. | — |
| **v2** | Agenda de recebimentos: tabelas `agreements` e `commitments` com backfill automático para empréstimos existentes. | `MIGRATION_1_2` |
| **v3** | Exclusão e inativação de clientes: coluna `isActive` (`DEFAULT 1`) em `persons` e ajuste da FK `audit_logs.personId` para `ON DELETE SET NULL` preservando histórico e gatilhos. | `MIGRATION_2_3` |
| **v4** | Modelos de cobrança de juros: colunas `chargeModel` (`DEFAULT 'PER_PERIOD'`) e `installmentCount` em `loans`, sem recriar tabelas existentes. | `MIGRATION_3_4` |

Os esquemas JSON gerados pelo KSP ficam versionados em `app/schemas/com.controlecredito.core.database.AppDatabase/`.

---

## Pré-requisitos e Execução

### Requisitos
- **JDK 17** (recomendado: Eclipse Temurin / Microsoft OpenJDK 17 ou JBR do Android Studio)
- **Android SDK** (API 35 instalada)
- **Android Studio** (opcional para abrir/depurar visualmente) ou linha de comando com emulador/dispositivo conectado

### Comandos principais

No **Linux / macOS**:
```bash
./gradlew testDebugUnitTest
./gradlew assembleDebug
./gradlew installDebug
./gradlew connectedDebugAndroidTest
```

No **Windows (PowerShell)**:
```powershell
.\gradlew.bat testDebugUnitTest
.\gradlew.bat assembleDebug
.\gradlew.bat installDebug
.\gradlew.bat connectedDebugAndroidTest
```

> Caso o `JAVA_HOME` do sistema não aponte para um JDK 17 válido no Windows, defina-o na sessão antes de rodar o Gradle:
> ```powershell
> $env:JAVA_HOME = "C:\caminho\para\jdk-17"
> ```

---

## Testes e Validação

### Suíte Unitária (JVM) — `./gradlew testDebugUnitTest`
**139 testes aprovados (0 falhas)** cobrindo:
- Motor financeiro (`FinanceEngineTest`, `PaymentProcessorTest`, `ReceiptModesTest`, `OverflowAndAuditTest`)
- Modelos de cobrança e simulação (`LoanSimulatorAndChargeModelTest`: *Capital inicial*, *Cada parcela*, *Por período* e ferramenta auxiliar de parcela desejada)
- Validações e formulários (`LoanValidatorTest`, `LoanFormParserTest`, `RenegotiationFormParserTest`, `InputParserTest`)
- Exclusão, inativação e reativação de clientes (`PersonDeletionAndInactivationTest`)
- Calendário, lembretes e relatórios (`CalendarEngineTest`, `ReminderPlannerTest`, `ReminderServiceTest`, `ReportBuilderTest`, `ReportPeriodTest`, `AuditHistoryTest`)
- ViewModels, estados (`isLoading`, listas vazias, erros, ações) e navegação (`FrontendViewModelsAndNavigationTest`)

### Suíte Instrumentada (Emulador / Dispositivo) — `./gradlew connectedDebugAndroidTest`
**8 testes aprovados (0 falhas)** com SQLite real, `PRAGMA foreign_keys = ON` e `IntegrityCallback`:
- `MigrationTest`: migrações `1 → 4`, `2 → 3` e `3 → 4` sem perda de dados, validando `isActive`, `chargeModel`, FK `RESTRICT` em `loans` e `SET NULL` em `audit_logs`.
- `PersonRepositoryRoomTest`: exclusão de cliente sem empréstimos com preservação de `audit_logs`, bloqueio de exclusão com empréstimo `ACTIVE`, `PAID` e `CANCELED`, inativação/reativação preservando pagamentos/estornos/renegociações/relatórios e bloqueio de novos empréstimos para inativos.

### CI (GitHub Actions)
O workflow [android.yml](file:///c:/Users/Rodri/Desktop/Projetos/ControleCredito/ControleCredito/.github/workflows/android.yml) executa `./gradlew --no-daemon test assembleDebug` em `push` e `pull_request` e publica o APK de debug, os relatórios de teste e os esquemas Room como artefatos.

---

## Documentação Complementar

- [docs/DATABASE.md](docs/DATABASE.md) — Detalhes do modelo de dados, estratégia de migração e gatilhos de integridade.
- [docs/ROADMAP.md](docs/ROADMAP.md) — Evolução planejada por fases.
- [docs/VALIDATION.md](docs/VALIDATION.md) — Histórico de validação da camada de domínio e SQL.
- [app/schemas/README.md](app/schemas/README.md) — Orientações sobre os esquemas exportados do Room.

---

## Roadmap

- [x] **Fases 1 e 2**: Fundação, cadastro de clientes, empréstimos, juros, amortização, estornos e auditoria imutável.
- [x] **Fase 3**: Agenda de recebimentos por modalidade, calendário, lembretes (WorkManager), renegociação, relatórios e banco v2.
- [x] **Gestão de Clientes (v3)**: Exclusão segura sem cascata (`SET NULL` em auditoria) e inativação/reativação com bloqueio de novos empréstimos.
- [x] **Frontend Material 3 e Modelos de Cobrança (v4)**: Dashboard real, tema escuro/claro persistido, 13 componentes compartilhados, tela simplificada *Adicionar crédito* (*Capital inicial*, *Cada parcela*, *Juros por período*, *Acordo personalizado*) com simulação em tempo real e campo bidirecional `Juros ⇄ Parcela`.
- [ ] **Fase 4 (Próxima etapa)**: Backup/restore criptografado, proteção por PIN/biometria e exportação de relatórios em PDF.
