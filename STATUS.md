# Status Atual — INSSAprova Android

## 1. Fase de Migração Multi-IA
- [x] Etapa 1: Auditoria de repositórios locais e remotos
- [x] Etapa 2: Verificação de commits, branches e alterações pendentes
- [x] Etapa 3: Verificação de integridade dos backups
- [x] Etapa 4: Criação da documentação de governança
- [/] Etapa 5: Registro de pendências técnicas e funcionalidades (Em andamento)
- [ ] Etapa 6: Configuração do Antigravity no Fedora
- [ ] Etapa 7: Tarefa de validação pontual
- [ ] Etapa 8: Teste de continuidade Antigravity + Codex
- [ ] Etapa 9: Validação de testes, compilação e publicação
- [ ] Etapa 10: Consolidação do novo fluxo

## 2. Estado do Código
- **Branch Atual de Trabalho:** `feature/migracao-multi-ia` (ou branch designada).
- **Estado do Git:** Documentação de governança inicializada.

## 3. Registro de Pendências Técnicas e Funcionalidades (Etapa 5)
- [ ] **Android / Build:** Verificar compatibilidade do Gradle e Android Gradle Plugin (AGP) com as versões atuais.
- [ ] **Firebase Integridade:** Revisar regras de segurança do Firestore/Auth e resiliência offline.
- [ ] **Funcionalidades:** Validar filtros por disciplina da banca Cebraspe e persistência local de simulados.
- [ ] **Testes:** Implementar testes unitários para ViewModels/UseCases principais.
- [ ] **Pipeline de Release:** Estruturar build automatizado de APK para distribuição no F-Droid/GitHub.

## 4. Validação da Continuidade Multi-IA (Etapa 8)
- [x] **Fluxo Antigravity -> Codex:** Homologado com sucesso na branch feature/validacao-antigravity.
- [x] **Divisão de Responsabilidades:** Antigravity (Arquitetura/Macro) + Codex (Autocomplete/Micro).
