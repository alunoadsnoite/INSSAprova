# Estrutura de Padronização Editorial — INSSAprova (ETAPA 3, Fase B — Parte 2)

Este documento define o esquema padronizado para questões do banco unificado,
garantindo consistência entre Android e Web, preservando o gabarito histórico
e permitindo auditoria editorial contínua.

## 1. Esquema de Dados da Questão

Cada questão no banco unificado deve seguir a estrutura abaixo:

```json
{
  "id": 12345,
  "subject": "Direito Previdenciário",
  "topic": "Aposentadorias e regras de transição",
  "discipline": "Direito Previdenciário",
  "subtopic": "Regras de transição",
  "prompt": "Texto completo da questão...",
  "options": ["A", "B", "C", "D", "E"],
  "correctIndex": 2,
  "explanation": "Explicação detalhada...",
  "source": "Autoral",
  "sourceType": "AUTORAL",
  "difficulty": "Médio",
  "legalReference": "Lei 8.213/1991, art. 26",
  "active": true,
  "canonicalId": null,
  "packId": null,
  "editorial": {
    "status": "approved",
    "legalStatus": "current",
    "licensingStatus": "autoral",
    "version": 1,
    "lastReviewedAt": "2026-12-05T00:00:00Z",
    "reviewedBy": "editorial-team",
    "notes": ""
  }
}
```

### Campos Obrigatórios

| Campo | Tipo | Descrição |
|-------|------|-----------|
| `id` | integer | ID único da questão |
| `subject` | string | Disciplina (da lista válida) |
| `prompt` | string | Enunciado da questão |
| `options` | array[string] | 2 a 10 alternativas |
| `correctIndex` | integer | Índice da alternativa correta (0-based) |
| `explanation` | string | Explicação da resposta |
| `source` | string | Fonte/origem da questão |
| `active` | boolean | Se a questão está ativa |

### Campos Opcionais Recomendados

| Campo | Tipo | Descrição |
|-------|------|-----------|
| `topic` | string | Tópico/assunto |
| `discipline` | string | Disciplina (reforço ao subject) |
| `subtopic` | string | Subtópico |
| `difficulty` | string | Fácil, Médio, Difícil |
| `legalReference` | string | Referência legal (lei, decreto, súmula) |
| `canonicalId` | integer | ID da questão canônica (para aliases) |
| `packId` | string | ID do pacote no Firestore |

### Campo Editorial (metadados de auditoria)

| Campo | Tipo | Descrição |
|-------|------|-----------|
| `editorial.status` | string | `approved`, `pending`, `quarantined`, `rejected` |
| `editorial.legalStatus` | string | `current`, `outdated`, `revoked`, `under-review` |
| `editorial.licensingStatus` | string | `autoral`, `licensed`, `authorization-required`, `unknown`, `quarantined` |
| `editorial.version` | integer | Versão da questão (incrementa a cada revisão) |
| `editorial.lastReviewedAt` | timestamp | Data da última revisão editorial |
| `editorial.reviewedBy` | string | Quem realizou a revisão |
| `editorial.notes` | string | Observações da revisão |

## 2. Disciplinas Válidas (Conteúdo Programático)

1. Direito Previdenciário (prioridade)
2. Português
3. Direito Administrativo
4. Direito Constitucional
5. Ética
6. Raciocínio Lógico
7. Informática

## 3. Níveis de Dificuldade Válidos

- Fácil
- Médio
- Difícil
- Não classificada

## 4. Status Editorial

| Valor | Descrição |
|-------|-----------|
| `approved` | Aprovada após revisão editorial |
| `pending` | Pendente de revisão |
| `quarantined` | Em quarentena (licenciamento duvidoso) |
| `rejected` | Rejeitada (não usar) |

## 5. Status Jurídico

| Valor | Descrição |
|-------|-----------|
| `current` | Legislação vigente |
| `outdated` | Desatualizada |
| `revoked` | Legislação revogada |
| `under-review` | Em revisão jurídica |

## 6. Status de Licenciamento

| Valor | Descrição |
|-------|-----------|
| `autoral` | Questão de autoria própria |
| `licensed` | Licença comercial comprovada |
| `authorization-required` | Autorização necessária |
| `unknown` | Origem não identificada |
| `quarantined` | Em quarentena editorial |

## 7. Preservação do Gabarito Histórico

O gabarito histórico (`correctIndex` no momento da resposta) deve ser preservado
em `Attempt.questionCorrectIndex` no Android e não ser recalculado retroativamente
quando uma questão é revisada.

## 8. Quarentena Editorial

Questões com possíveis restrições de direitos autorais são colocadas em quarentena:
- `editorial.status = "quarantined"`
- `editorial.licensingStatus = "quarantined"`
- Não são excluídas definitivamente
- IDs, aliases e histórico dos alunos são preservados
- Requerem revisão editorial antes de publicação

## 9. Auditoria Estrutural vs Revisão Jurídica

- **Auditoria estrutural automatizada**: Campos ausentes, inválidos, duplicatas, formatação. Executada via `scripts/audit-editorial.mjs`.
- **Revisão jurídica efetivamente realizada**: Verificação manual de fontes oficiais (Planalto, DOU, INSS, STF, STJ, TNU). NÃO executada neste script.

Não declarar revisão integral quando apenas verificações automatizadas foram executadas.

## 10. Relatórios Gerados

| Arquivo | Descrição |
|---------|-----------|
| `audit-output/audit-report.md` | Relatório completo em Markdown |
| `audit-output/audit-report.json` | Relatório completo em JSON |
| `audit-output/quarantine-report.md` | Questões em quarentena (Markdown) |
| `audit-output/quarantine-report.json` | Questões em quarentena (JSON) |

## 11. Exemplo de Questão Padronizada

```json
{
  "id": 15001,
  "subject": "Direito Previdenciário",
  "topic": "Aposentadoria por idade",
  "discipline": "Direito Previdenciário",
  "subtopic": "Regras de transição",
  "prompt": "Sobre as regras de transição da aposentadoria por idade introduzidas pela Emenda Constitucional 103/2019, assinale a afirmativa correta.",
  "options": ["Idade mínima de 60 anos para homens", "Idade mínima de 55 anos para mulheres", "Idade mínima de 65 anos para homens e 62 para mulheres", "Idade mínima de 70 anos para ambos os sexos", "Não há idade mínima"],
  "correctIndex": 2,
  "explanation": "A EC 103/2019 estabeleceu idade mínima de 65 anos para homens e 62 anos para mulheres na regra de transição.",
  "source": "Autoral",
  "sourceType": "AUTORAL",
  "difficulty": "Médio",
  "legalReference": "Emenda Constitucional 103/2019, art. 1º",
  "active": true,
  "canonicalId": null,
  "packId": null,
  "editorial": {
    "status": "approved",
    "legalStatus": "current",
    "licensingStatus": "autoral",
    "version": 1,
    "lastReviewedAt": "2026-12-05T00:00:00Z",
    "reviewedBy": "editorial-team",
    "notes": "Verificada contra EC 103/2019"
  }
}
```
