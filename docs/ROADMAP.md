# Roadmap — ControleCredito

## Fases 1 e 2 — Fundação e controle financeiro  [concluídas]
## Fase 3 — Gestão  [em revisão]
- [x] Agenda de recebimentos por modalidade (somente juros, somente principal, juros + principal, livre negociação)
- [x] Calendário dia/semana/mês/lista com o valor combinado (principal da dívida só como informação)
- [x] Lembretes: 30, 15, 7 dias, no dia e cobrança após o atraso (+1, +7); cancelam ao quitar e reagendam ao renegociar
- [x] Relatórios com filtros (hoje, 7/15 dias, mês atual/anterior, personalizado) e relatório individual com histórico de auditoria
- [x] Renegociação (novo acordo/vencimento, histórico preservado)
- [x] Banco v2 com migração, gatilhos de integridade, Gradle Wrapper, CI
- [ ] Validar compilação Android (`./gradlew test assembleDebug`) e gerar `app/schemas/*.json`
## Fase 4 — Finalização
- [ ] Backup criptografado, PIN/biometria, PDF, testes finais, APK
