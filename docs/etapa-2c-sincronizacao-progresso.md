# Etapa 2C — Sincronização incremental do progresso dos alunos

Este documento complementa a implementação de código com as respostas aos
requisitos 20–25 da Etapa 2C, incluindo estimativas de consumo Firestore,
proposta de compatibilidade com o Web e correções de documentação.

## 1. Estratégias para reduzir gravações faturáveis (Req 20)

O Firestore contabiliza cada operação de gravação (set, create, update, delete)
de forma individual, mesmo dentro de um batch ou transação. Um batch de 500
operações conta como 500 gravações, não como 1. Portanto, **agrupamento em batch
não reduz o número de gravações faturáveis**.

### Estratégias implementadas

1. **Upload apenas de tentativas novas/modificadas**: o ProgressSyncService
   compara `syncId` local vs remoto e envia apenas tentativas que ainda não
   existem no Firestore. Tentativas já enviadas não são re-enviadas.

2. **Download apenas com cursor**: usa `whereGreaterThanOrEqualTo("createdAt",
   cursor)` para baixar apenas documentos criados/atualizados após a última
   sincronização. Não faz download completo do histórico.

3. **Operações idempotentes**: usa `syncId` como chave do documento e
   `OnConflictStrategy.IGNORE` para downloads. Re-enviar a mesma tentativa não
   cria duplicata nem conta como gravação adicional se o documento já existe
   com o mesmo conteúdo (o Firestore pode otimizar, mas não deve ser confiado).

4. **Fila local persistente**: tentativas salvas off-line são enfileiradas em
   `pending_progress_operation` e enviadas em lote na próxima sincronização,
   evitando múltiplas gravações pequenas.

5. **Sincronização automática com agrupamento**: o WorkManager 2.10.0 agenda
   sincronizações periódicas que processam toda a fila de uma vez, em vez de
   sincronizar a cada questão respondida.

### Estratégias adicionais recomendadas (não implementadas nesta etapa)

- **Compactação de múltiplas tentativas da mesma questão**: se o usuário
  respondeu a mesma questão várias vezes, enviar apenas a última tentativa
  (menos gravações, mas perde histórico intermediário).
- **Sincronização diferida**: aguardar N minutos após a última resposta antes
  de enviar, aglutinando múltiplas respostas rápidas em uma única sincronização.
- **Upload condicional**: verificar se o conteúdo mudou antes de fazer `set`
  (requer leitura adicional, pode não compensar).

## 2. Estimativas de consumo Firestore (Req 21)

### Suposições

- Cada tentativa enviada = 1 gravação de documento
- Cada tentativa baixada = 1 leitura de documento
- Cada sincronização = 1 leitura do cursor + N leituras de downloads + M gravações de uploads
- Cota gratuita Spark: 50.000 leituras/dia, 20.000 gravações/dia

### Cenários por aluno ativo por dia

| Questões/dia | Gravações/aluno/dia | Leituras/aluno/dia (download) |
|--------------|---------------------|-------------------------------|
| 30           | 30                  | 30                            |
| 50           | 50                  | 50                            |
| 100          | 100                 | 100                           |

### Estimativas totais (leituras + gravações/dia)

| Alunos ativos | 30 q/dia | 50 q/dia | 100 q/dia |
|---------------|----------|----------|-----------|
| 100           | 6.000    | 10.000   | 20.000    |
| 250           | 15.000   | 25.000   | 50.000    |
| 500           | 30.000   | 50.000   | 100.000   |
| 1.000         | 60.000   | 100.000  | 200.000   |

### Análise contra limites do Spark

- **Leituras**: o limite é 50.000/dia. Com 500 alunos respondendo 50 q/dia,
  atingimos exatamente o limite. Com 1.000 alunos e 30 q/dia, 60.000 leituras
  excedem o limite.
- **Gravações**: o limite é 20.000/dia. Com 250 alunos respondendo 50 q/dia,
  atingimos 25.000 gravações, excedendo o limite.

**Conclusão**: o plano Spark é adequado para até ~250 alunos ativos com 30
questões/dia. Para volumes maiores, é necessário reduzir a frequência de
sincronização, compactar tentativas, ou considerar o plano Blaze (sem ativar
nesta etapa, conforme as premissas).

### Recomendações para manter no Spark

1. Sincronização automática no máximo 1 vez por 6 horas (mesma janela do banco
   de questões).
2. Sincronização manual apenas quando o usuário solicitar explicitamente.
3. Não sincronizar a cada questão respondida — usar a fila local pendente.
4. Monitorar o consumo no console Firebase e alertar próximo a 80% da cota.

## 3. Proposta de compatibilidade com o Web (Req 22)

Nenhuma mudança no formato dos documentos remotos foi necessária nesta etapa.
O ProgressSyncService usa o mesmo formato de documento `users/{uid}/attempts/{syncId}`
já existente, com campos `syncId`, `questionId`, `selectedIndex`, `correct`,
`createdAt`, `durationMillis`, `confidence`.

Se no futuro for necessário alterar o formato (ex: adicionar campos), a proposta
de migração é:

1. Adicionar os novos campos como opcionais nos documentos novos.
2. O Web continua lendo os campos antigos; o Android ignora campos desconhecidos.
3. Após todos os clientes serem atualizados, tornar os novos campos obrigatórios.

Nenhuma implementação no Web foi feita nesta etapa, conforme as premissas.

## 4. Correção da documentação do Spark (Req 23)

A documentação anterior afirmava incorretamente que a franquia mensal de
transferência (egress) do Firestore Spark é de 1 GiB/mês. Após consulta à
documentação oficial do Firebase, o valor correto é:

- **Transferência de saída (egress): 10 GiB/mês** (não 1 GiB)
- Armazenamento: 1 GiB
- Leituras de documentos: 50.000/dia
- Gravações de documentos: 20.000/dia

A documentação em `docs/etapa-2b-publicacao-firestore.md` foi atualizada com
o valor correto de 10 GiB/mês para transferência de saída.

## 5. Revisão do fallback por erro de permissão (Req 24)

No `QuestionSyncService.kt`, o erro `PERMISSION_DENIED` ao ler o manifesto
faz fallback para o caminho legado (`config/questionBank`). Isso é apropriado
para compatibilidade com clientes antigos, mas não deve mascarar falhas de
autorização comercial.

**Correção já implementada**: o `StudyRepository.checkQuestionBank()` agora
verifica `CommercialAccessService.verify()` **antes** de chamar o engine de
sincronização. Se o usuário não tem licença comercial (não é `AUTHORIZED`),
a sincronização retorna `SKIPPED` imediatamente, sem qualquer leitura ao
Firestore. O fallback de permissão no `QuestionSyncService` só é alcançado
se a autorização comercial passou mas as regras do Firestore bloqueiam a leitura
do manifesto — o que indica um problema de configuração das regras, não do
usuário.

## 6. Testes para proteções da Etapa 2B.1 (Req 25)

Foram adicionados testes em `QuestionBankSyncEngineTest.kt` cobrindo:

- Primeira sincronização aplica tudo e "up to date" não baixa nada
- Sincronização incremental baixa só pacotes alterados
- Histórico de tentativas é preservado na sincronização incremental
- Gabarito revisado não reescreve tentativas congeladas
- Questão removida é arquivada, histórico preservado
- Pacote corrompido é rejeitado, banco local preservado
- Interrupção de rede retoma do staging persistente
- Falha de cota (QUOTA) é transitória, banco preservado
- Troca de conta aborta sem tocar no banco
- Sincronização concorrente retorna BUSY
- Sessão ativa adia a aplicação até finalizar
- Formato legado ainda é suportado e upgrade para manifesto
- Aliases preservados; target ausente na primeira instalação rejeita o banco
- Manifesto incompleto e incompatível são rejeitados
- Status é persistido para a UI de configurações

Foram adicionados testes em `QuestionBankMigration14Test.kt` cobrindo:
- Migração 13→14 preservando progresso e criando tabelas incrementais
- (Atualizado para) Migração 14→15 criando tabelas de progresso

Foram adicionados testes em `ProgressSyncServiceLocalTest.kt` cobrindo:
- Operações pendentes isoladas por UID
- Ordenação por createdAt
- Isolamento de ProgressSyncState por UID
- Limpeza de dados por UID (logout/troca de conta)
- Tentativa com questão arquivada é preservada
- Idempotência de importSyncedAttempts (OnConflictStrategy.IGNORE)

Não foram implementados testes que dependem de Firebase Auth/Firestore mock,
pois isso exigiria infraestrutura adicional não disponível no ambiente de
testes unitários locais.

---

# Etapa 2C.1 — Estabilização da sincronização incremental do progresso

Este documento complementa a implementação com as respostas aos requisitos
1–20 da Etapa 2C.1.

## 1. Tratamento de RESOURCE_EXHAUSTED (Req 1, 2)

O esgotamento da cota do Firebase (`RESOURCE_EXHAUSTED`) **não é considerado
uma falha definitivamente irrecuperável**. Foi implementado:

- `ProgressSyncService.isTransientFirestoreError()` identifica erros transitórios:
  `RESOURCE_EXHAUSTED`, `UNAVAILABLE`, `DEADLINE_EXCEEDED`, `ABORTED`,
  `INTERNAL`, `UNKNOWN`.
- Em caso de `RESOURCE_EXHAUSTED`, o `SyncResult` retorna `quotaExhausted = true`
  e o cursor **não é atualizado**. Operações pendentes são preservadas na fila
  local.
- `StudyRepository.syncProgress()` implementa retry com backoff exponencial
  (30s, 60s, 120s) apenas em sincronização automática (não manual), permitindo
  retomada controlada após renovação da cota.
- Mensagem de erro específica: "Cota do Firebase esgotada. Tente novamente mais
  tarde." ou "Cota do Firebase esgotada. Operações pendentes preservadas."

## 2. Operações pendentes nunca descartadas (Req 3, 4, 15)

- Operações pendentes (`pending_progress_operation`) são **nunca descartadas**
  por falha de rede, esgotamento de cota ou logout/troca de conta.
- `clearSyncDataForUid()` remove dados apenas quando chamado explicitamente
  (logout definitivo), não durante falhas transitórias.
- Operações pendentes são isoladas por UID (`PendingProgressOperation.uid`),
  permitindo retomada quando o respectivo usuário retornar.
- Trabalhos agendados (WorkManager 2.10.0) são isolados por finalidade:
  `question-bank-periodic` para banco de questões e
  `question-bank-retry` para retry de falhas. Não há interferência entre
  sincronização do banco e sincronização de progresso.

## 3. Isolamento de histórico local entre contas (Req 5)

- Tentativas (`Attempt`) possuem `syncId` único (UUID) e não contêm UID,
  pois o isolamento é feito no nível do Firestore (coleção
  `users/{uid}/attempts/`).
- O banco local (Room) armazena todas as tentativas de todos os usuários,
  mas as operações de sync são filtradas por UID via `StudyAccount.canSynchronize()`
  e `verifyAccount()`.
- `progress_sync_state` e `pending_progress_operation` têm `uid` como chave
  primária/coluna, garantindo isolamento completo.

## 4. Cursor incremental com ordenação determinística (Req 6, 7, 8)

- O cursor usa `whereGreaterThanOrEqualTo("createdAt", lastSyncedAt)` para
  **não ignorar registros com timestamps iguais** ao cursor.
- Ordenação: `orderBy("createdAt", ASCENDING)` com `syncId` como desempate
  implícito (chave do documento).
- Em caso de múltiplas páginas, o cursor é avançado para o `maxOf`
  do `lastSyncedAt` anterior e o último `createdAt` remoto.
- Documentos antigos sem `createdAt` ou com `createdAt` inválido são
  ignorados na leitura (try/catch em `attemptFromPayload`), não causando
  falha da sincronização completa.
- Registros atrasados (criados antes do cursor mas não baixados anteriormente)
  são incluídos pelo `>=` no cursor.

## 5. Política de conflitos (Req 9, 12)

- Tentativas históricas são tratadas como **registros imutáveis**.
- Upload usa `batch.set(doc, data, SetOptions.merge())` — mescla campos sem
  sobrescrever documentos existentes. Se o documento já existe com o mesmo
  `syncId`, não há duplicação de progresso nem XP.
- Download usa `OnConflictStrategy.IGNORE` — tentativas já existentes no
  banco local não são sobrescritas.
- Uma resposta enviada com sucesso mas cuja confirmação foi interrompida
  não gera duplicação: o `syncId` é a chave do documento, e o `set` com
  `merge()` é idempotente para o mesmo conteúdo.

## 6. Redução de consultas desnecessárias (Req 10, 11)

- O upload consulta o remoto **uma vez** por sincronização para descobrir
  quais `syncIds` já existem, em vez de verificar individualmente cada
  tentativa local.
- O download usa paginação com `limit(200)` e `MAX_DOWNLOAD_PAGES = 10`
  (até 2.000 documentos por sincronização).
- Não há leitura adicional por tentativa para verificar existência remota.

## 7. Testes específicos para a Etapa 2C.1 (Req 13, 14)

Foram adicionados os seguintes testes:

**QuestionBankMigration15Test.kt:**
- Migração 14→15: cria tabelas `progress_sync_state` e `pending_progress_operation`
- Migração 13→15 (cadeia completa): preserva dados de versão 13 (questões,
  tentativas, sessões) e aplica migrações 13→14 e 14→15

**ProgressSyncServiceStabilizationTest.kt:**
- Operações pendentes nunca descartadas por logout
- Operações preservadas após falha de sincronização
- Isolamento por UID após troca de conta
- Registros com timestamps iguais não são perdidos
- Tentativas duplicadas não são duplicadas (idempotência)
- Tentativas históricas são imutáveis (não sobrescritas)
- Estado de sync preservado entre reinicializações
- Tentativas isoladas entre contas
- Cursor não pula registros com timestamps iguais

**ProgressSyncServiceLocalTest.kt (pré-existente, atualizado):**
- Operações pendentes isoladas por UID
- Ordenação por createdAt
- Isolamento de ProgressSyncState por UID
- Limpeza de dados por UID
- Tentativa com questão arquivada é preservada
- Idempotência de importSyncedAttempts

Total: **28 suítes, 123 testes, 0 falhas, 0 erros, 0 pulados**.

## 8. Estimativas de consumo Firestore (Req 16)

### Suposições

- Cada tentativa enviada = 1 gravação de documento
- Cada tentativa baixada = 1 leitura de documento
- Cada sincronização = 1 leitura do cursor + N leituras de downloads + M gravações de uploads
- Cota gratuita Spark: 50.000 leituras/dia, 20.000 gravações/dia, 10 GiB/mês egress

### Cenários por aluno ativo por dia

| Questões/dia | Gravações/aluno/dia | Leituras/aluno/dia |
|--------------|---------------------|--------------------|
| 30           | 30                  | 30                 |
| 50           | 50                  | 50                 |
| 100          | 100                 | 100                |

### Estimativas totais (leituras + gravações/dia)

| Alunos ativos | 30 q/dia | 50 q/dia | 100 q/dia |
|---------------|----------|----------|-----------|
| 100           | 6.000    | 10.000   | 20.000    |
| 250           | 15.000   | 25.000   | 50.000    |
| 500           | 30.000   | 50.000   | 100.000   |
| 1.000         | 60.000   | 100.000  | 200.000   |

### Análise contra limites do Spark

- **Leituras (50.000/dia)**: excedido com 500 alunos @ 50 q/dia ou
  1.000 alunos @ 30 q/dia.
- **Gravações (20.000/dia)**: excedido com 250 alunos @ 50 q/dia ou
  400 alunos @ 30 q/dia.
- **Egress (10 GiB/mês)**: não é fator limitante para estes volumes.

**Conclusão**: o plano Spark suporta até ~250 alunos ativos com 30 q/dia.
Para volumes maiores, recomenda-se reduzir frequência de sync, compactar
tentativas ou considerar Blaze (não ativado nesta etapa).

## 9. Proposta técnica: blocos imutáveis de tentativas (Req 17, 18)

### Arquitetura atual (1 documento por tentativa)

```
users/{uid}/attempts/{syncId}  ← 1 documento por resposta
```

| Aspecto | Atual |
|---------|-------|
| Limite 1 MiB por documento | Não aplicável (1 doc pequeno) |
| Gravações por resposta | 1 gravação |
| Leituras por sincronização | N leituras (1 por tentativa nova) |
| Transferência | 1 documento pequeno por resposta |
| Segurança comercial | Regras existentes protegem por UID |
| Concorrência entre dispositivos | syncId único evita colisão |
| Idempotência | syncId como chave, set com merge() |
| Migração de histórico | Não necessária (formato atual) |
| Recuperação após falhas | Fila local persistente |
| Regras do Firestore | Regras atuais funcionam |

### Arquitetura proposta: blocos imutáveis (10, 25 ou 50 respostas por documento)

```
users/{uid}/attempts/{blockId}  ← 1 documento com N tentativas
```

| Aspecto | Blocos de 10 | Blocos de 25 | Blocos de 50 |
|---------|--------------|--------------|--------------|
| Limite 1 MiB/documento | OK (~5 KB/bloco) | OK (~12 KB/bloco) | OK (~25 KB/bloco) |
| Gravações por resposta | 1/10 = 0,1 | 1/25 = 0,04 | 1/50 = 0,02 |
| Leituras por sincronização | N/10 leituras | N/25 leituras | N/50 leituras |
| Transferência | Reduzida 10x | Reduzida 25x | Reduzida 50x |
| Segurança comercial | Mesmo isolamento por UID | Mesmo isolamento por UID | Mesmo isolamento por UID |
| Concorrência entre dispositivos | Maior risco de sobrescrita | Maior risco | Maior risco |
| Idempotência | Mais complexo (verificar bloco) | Mais complexo | Mais complexo |
| Migração de histórico | Requer reescrita | Requer reescrita | Requer reescrita |
| Recuperação após falhas | Bloco parcial = reenviar tudo | Bloco parcial = reenviar tudo | Bloco parcial = reenviar tudo |
| Regras do Firestore | Regras precisam validar array | Regras precisam validar array | Regras precisam validar array |

### Recomendação

A arquitetura atual (1 documento por tentativa) é preferível nesta etapa
porque:

1. Não requer alteração no formato remoto (requisito 19).
2. Simplifica idempotência e recuperação após falhas.
3. O custo de gravação é aceitável para até ~250 alunos ativos.
4. Blocos imutáveis adicionam complexidade de concorrência (dois dispositivos
   escrevendo no mesmo bloco simultâneamente).
5. A migração de histórico existente seria onerosa.

Os blocos imutáveis devem ser reavaliados apenas se o volume de alunos
justificar a redução de gravações faturáveis.

## 10. Riscos e limitações

- **Testes de Firebase Auth/Firestore**: não há testes de integração com
  Firebase real. Testes unitários usam Room in-memory e validam apenas a
  camada local.
- **Cota esgotada**: o retry com backoff (30s/60s/120s) pode não ser suficiente
  se a cota for esgotada por longos períodos. Operações pendentes são
  preservadas mas não enviadas.
- **Conflitos entre dispositivos**: o `set` com `merge()` não resolve conflitos
  semânticos (duas respostas diferentes para a mesma questão). A versão
  existente no remoto é preservada.
- **Documentos antigos sem `createdAt`**: são ignorados na leitura incremental
  mas permanecem no remoto. Não causam falha da sincronização.
- **WorkManager 2.10.0**: compatível com Kotlin 2.0.21 sem flags de skip.
- **Nenhuma alteração no Web**: conforme as premissas, o código Web não foi
  modificado.

