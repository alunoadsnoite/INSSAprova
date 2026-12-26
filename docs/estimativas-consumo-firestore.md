# Estimativas de Consumo do Firebase — Etapa 3

Este documento apresenta estimativas detalhadas de consumo do Firestore no plano
gratuito Spark, considerando tanto o Android quanto o Web, com separação entre
leituras e gravações.

## 1. Limites do Plano Spark (Grátis)

| Recurso | Limite Gratuito |
|---------|-----------------|
| Leituras de documentos | 50.000/dia |
| Gravações de documentos | 20.000/dia |
| Exclusões de documentos | 20.000/dia (contam como gravações) |
| Armazenamento | 1 GiB |
| Transferência de saída (egress) | 10 GiB/mês |

**Importante:** Operações em batch não reduzem o número de gravações contabilizadas.
Um batch de 500 operações conta como 500 gravações individuais.

---

## 2. Sincronização de Progresso do Aluno (Attempts)

### 2.1 Custo por Sincronização

Cada sincronização incremental envolve:

| Operação | Leituras | Gravações | Notas |
|----------|----------|-----------|-------|
| Consulta cursor (createdAt >= último sync) | 1 a N | 0 | Depende do número de páginas |
| Download de tentativas novas | N | 0 | 1 leitura por documento baixado |
| Upload de tentativas locais | 0 | M | 1 gravação por documento enviado |
| Verificação de existência (syncId) | 1 | 0 | Uma consulta por sincronização |

**Não há leitura adicional por tentativa para verificar existência remota.** O
cliente consulta uma vez para descobrir quais syncIds já existem no remoto.

### 2.2 Cenários por Aluno Ativo por Dia

| Questões/dia | Tentativas/dia | Gravações (upload) | Leituras (download) | Total por aluno |
|--------------|----------------|--------------------|---------------------|-----------------|
| 30 | 30 | 30 | 30 | 60 |
| 50 | 50 | 50 | 50 | 100 |
| 100 | 100 | 100 | 100 | 200 |

### 2.3 Totais por Número de Alunos

| Alunos | 30 q/dia | 50 q/dia | 100 q/dia |
|--------|----------|----------|-----------|
| 100 | 6.000 | 10.000 | 20.000 |
| 250 | 15.000 | 25.000 | 50.000 |
| 500 | 30.000 | 50.000 | 100.000 |
| 1.000 | 60.000 | 100.000 | 200.000 |

### 2.4 Análise contra Limites Spark

- **Leituras (50.000/dia):** Excedido com 500 alunos @ 50 q/dia ou 1.000 alunos @ 30 q/dia
- **Gravações (20.000/dia):** Excedido com 250 alunos @ 50 q/dia ou 400 alunos @ 30 q/dia

---

## 3. Sincronização do Banco de Questões

### 3.1 Custo por Sincronização

| Operação | Leituras | Gravações | Notas |
|----------|----------|-----------|-------|
| Ler manifesto (config/questionBankManifest) | 1 | 0 | Uma leitura por verificação |
| Download de pacotes alterados | P | 0 | 1 leitura por pacote alterado |
| Upload de pacotes (apenas admin) | 0 | P | Apenas na publicação |

Onde P = número de pacotes alterados desde a última sincronização.

### 3.2 Frequência

A sincronização automática respeita o intervalo mínimo de 6 horas (máximo 4 vezes
por dia por usuário).

### 3.3 Totais por Número de Alunos (apenas leituras)

| Alunos | Verificações/dia | Leituras (manifesto) | Leituras (pacotes, 1 alterado) |
|--------|------------------|----------------------|--------------------------------|
| 100 | 400 | 400 | 400 |
| 250 | 1.000 | 1.000 | 1.000 |
| 500 | 2.000 | 2.000 | 2.000 |
| 1.000 | 4.000 | 4.000 | 4.000 |

O custo de leitura do banco de questões é insignificante comparado ao progresso.

---

## 4. Armazenamento Acumulado

### 4.1 Tentativas de Progresso

Cada tentativa armazena aproximadamente 200 bytes no Firestore:

| Alunos | Tentativas/dia | Armazenamento/dia | Armazenamento/mês |
|--------|----------------|-------------------|-------------------|
| 100 | 3.000 | 600 KB | 18 MB |
| 250 | 7.500 | 1,5 MB | 45 MB |
| 500 | 15.000 | 3 MB | 90 MB |
| 1.000 | 30.000 | 6 MB | 180 MB |

### 4.2 Pacotes de Questões

Cada pacote tem até 150 questões e ~850 KiB de questionsJSON:

| Versões mantidas | Pacotes/versão | Tamanho/versão |
|------------------|----------------|----------------|
| 1 | 82 | ~70 MB |
| 6 | 82 | ~420 MB |
| 12 | 82 | ~840 MB |

**Recomendação:** Reter no máximo 6 a 12 versões de pacotes antigos para não
exceder o limite de 1 GiB de armazenamento do Spark.

### 4.3 Índices do Firestore

O Firestore cria índices automaticamente para campos consultados. Cada índice
consome armazenamento proporcional ao número de documentos. Para 10.000 tentativas
com índices em createdAt, uid, syncId, o consumo é marginal (alguns MB).

---

## 5. Transferência Mensal (Egress)

### 5.1 Por Aluno Ativo

| Questões/dia | Dados/dia (upload+download) | Dados/mês (30 dias) |
|--------------|----------------------------|---------------------|
| 30 | ~120 KB | ~3,6 MB |
| 50 | ~200 KB | ~6 MB |
| 100 | ~400 KB | ~12 MB |

### 5.2 Totais

| Alunos | 30 q/dia | 50 q/dia | 100 q/dia |
|--------|----------|----------|-----------|
| 100 | 360 MB | 600 MB | 1,2 GB |
| 250 | 900 MB | 1,5 GB | 3 GB |
| 500 | 1,8 GB | 3 GB | 6 GB |
| 1.000 | 3,6 GB | 6 GB | 12 GB |

O limite de 10 GiB/mês de egress do Spark é atingido com ~1.000 alunos @ 100 q/dia.

---

## 6. Novas Instalações

Uma nova instalação baixa o banco completo pela primeira vez:

| Item | Tamanho |
|------|---------|
| Banco completo (12.229 questões) | ~70 MB |
| Manifesto + metadados | ~50 KB |
| Primeira sincronização de progresso | 0 KB (sem histórico) |

Para 100 novas instalações/mês: ~7 GB de transferência de saída.

---

## 7. Atualizações Incrementais

Quando o banco de questões é atualizado, apenas pacotes alterados são baixados:

| Cenário | Pacotes alterados | Dados baixados |
|---------|------------------|----------------|
| Questões revisadas (1 pacote) | 1 | ~850 KB |
| Novas questões (5 pacotes) | 5 | ~4,2 MB |
| Revisão geral (20 pacotes) | 20 | ~17 MB |

---

## 8. Comparação: Tentativas Individuais vs Blocos Imutáveis

| Aspecto | Individual (atual) | Blocos de 10 | Blocos de 25 | Blocos de 50 |
|---------|-------------------|--------------|--------------|--------------|
| Gravações por resposta | 1 | 0,1 | 0,04 | 0,02 |
| Leituras por sincronização | N | N/10 | N/25 | N/50 |
| Limite 1 MiB por documento | Não aplicável | OK (~5 KB) | OK (~12 KB) | OK (~25 KB) |
| Segurança comercial | Regras existentes | Regras precisam validar array | Regras precisam validar array | Regras precisam validar array |
| Concorrência entre dispositivos | Baixa colisão | Maior risco | Maior risco | Maior risco |
| Idempotência | syncId como chave | Mais complexo | Mais complexo | Mais complexo |
| Migração de histórico existente | Não necessária | Requer reescrita | Requer reescrita | Requer reescrita |
| Recuperação após falhas | Fila local persistente | Bloco parcial = reenviar tudo | Bloco parcial = reenviar tudo | Bloco parcial = reenviar tudo |

**Recomendação:** Manter arquitetura individual (1 documento por tentativa).
Não implementar blocos sem autorização específica.

---

## 9. Consumo Combinado (Android + Web)

O Web utiliza a mesma infraestrutura Firestore que o Android. O consumo total
é a soma de ambas as plataformas. Como um aluno pode usar ambas, o consumo real
pode ser até 2x o estimado para uma única plataforma.

| Alunos | 30 q/dia | 50 q/dia | 100 q/dia |
|--------|----------|----------|-----------|
| 100 (1 plataforma) | 6.000 | 10.000 | 20.000 |
| 100 (2 plataformas) | 12.000 | 20.000 | 40.000 |
| 250 (1 plataforma) | 15.000 | 25.000 | 50.000 |
| 250 (2 plataformas) | 30.000 | 50.000 | 100.000 |

---

## 10. Recomendações para Manter no Spark

1. **Sincronização automática no máximo 1 vez por 6 horas** (mesma janela do banco de questões)
2. **Sincronização manual apenas quando o usuário solicitar explicitamente**
3. **Não sincronizar a cada questão respondida** — usar a fila local pendente
4. **Reter no máximo 6 a 12 versões de pacotes antigos** (armazenamento)
5. **Monitorar o consumo no console Firebase** e alertar próximo a 80% da cota
6. **Não implementar armazenamento em blocos** sem autorização específica

---

## 11. Estratégia de Rollback

O publicador (`scripts/publish-question-bank.mjs`) salva o manifesto anterior
em `questionBankManifest.previous.json` antes de sobrescrever. Isso permite
restaurar o manifesto anterior sem depender exclusivamente da exclusão do
manifesto atual.

Para rollback:
1. Restaurar `questionBankManifest.previous.json` como `questionBankManifest`
2. Manter os pacotes antigos no Firestore (não excluir)
3. Clientes voltam a baixar pacotes do manifesto anterior

---
