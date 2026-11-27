# Esquemas exportados do Room

O Room grava aqui `com.controlecredito.core.database.AppDatabase/<versão>.json` a cada build
(`room.schemaLocation` em `app/build.gradle.kts`). **Versione estes arquivos** (git): são a base dos testes de
migração (`app/src/androidTest/.../MigrationTest.kt`).

Estado desta entrega: o JSON não pôde ser gerado porque o ambiente de validação não tem Android SDK/AGP
(o esquema é produzido pelo compilador do Room durante o build). Para gerá-los:

1. `./gradlew :app:kspDebugKotlin` → cria `2.json` (esquema atual).
2. Para `1.json`: faça o build do ZIP da Fase 3 anterior (banco versão 1) e copie o JSON gerado.
