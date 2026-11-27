# Validação fora do Android (reprodutível)

Ferramentas usadas para validar tudo que não depende do Android SDK. Requer JDK 17+ e `kotlinc` 2.0.x.

1. **Testes unitários** (lógica pura de `src/main` + `src/test`): compile `domain/**`, `core/common/InputParser.kt`,
   `core/common/Money.kt`, `feature/loans/*Parser.kt` e todos os `src/test` junto com `shim/` (mini-JUnit e `@Inject`)
   e execute `RunnerKt <classes de teste>`. Com o Gradle, o mesmo código roda com `./gradlew test` (JUnit real).
2. **Cenário real**: `shim/Dump2.kt` roda o motor (todas as modalidades, renegociação, estorno) e imprime INSERTs,
   o SQL da migração e os gatilhos. Gere com `java -Dfile.encoding=UTF-8 -Dstdout.encoding=UTF-8 ... Dump2Kt > /tmp/val/scenario2.sql`.
3. **SQL**: `python3 validate_sql.py` extrai as `@Query` reais dos DAOs, aplica `v1.sql` + migração + gatilhos
   num SQLite e confere agenda, lista, relatórios por período, auditoria, migração (dados preservados) e integridade.
   (Ajuste os caminhos `/tmp/val` e `SRC` no topo do script.)
4. **Checagem de tipos** da camada de dados/ViewModels: `stubs/` contém stubs mínimos de Room, Hilt e coroutines;
   compile `data/local`, `data/repository`, `core/database`, `domain/**` e os ViewModels com `stubs/*.kt`.

Nada disso substitui `./gradlew test assembleDebug` num ambiente com Android SDK.
