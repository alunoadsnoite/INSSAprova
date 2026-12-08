# Relatório de Auditoria Editorial e de Licenciamento

Gerado em: 2026-12-05T01:12:21.611Z
Banco auditado: unified-bank-output/questions-unified.json

## Resumo Executivo

| Métrica | Valor |
|---------|-------|
| Total auditado | 12.229 |
| Questões aprovadas | 0 |
| Questões pendentes | 12.229 |
| Questões desatualizadas | 0 |
| Problemas de classificação | 12.462 |
| Problemas de licenciamento | 6.702 |
| Questões em quarentena | 188 |

## Problemas por Tipo

- **missing_discipline**: 12.229
- **missing_subtopic**: 12.229
- **missing_legal_reference**: 7.146
- **suspicious_source**: 400
- **missing_difficulty**: 233
- **duplicate_prompt**: 3

## Problemas por Severidade

| Severidade | Quantidade |
|------------|------------|
| Crítico | 0 |
| Aviso | 20.011 |
| Informativo | 12.229 |

## Resumo de Licenciamento

- **Origem não identificada**: 6.514
- **Autoral**: 5.527
- **Autorização necessária**: 188

## Cobertura por Disciplina

- **Direito Previdenciário**: 8.334 questões, 24.141 com problemas
- **Português**: 858 questões, 1.778 com problemas
- **Direito Administrativo**: 673 questões, 1.395 com problemas
- **Direito Constitucional**: 653 questões, 1.336 com problemas
- **Raciocínio Lógico**: 601 questões, 1.300 com problemas
- **Ética**: 566 questões, 1.162 com problemas
- **Informática**: 544 questões, 1.128 com problemas

## Recomendações

- Revisar manualmente todas as questões marcadas como "critical" ou "warning".
- Questões em quarentena (licenciamento duvidoso) não devem ser publicadas sem auditoria editorial.
- Verificar referências legais para questões de Direito Previdenciário com fontes oficiais (Planalto, DOU, INSS, STF, STJ, TNU).
- Atualizar questões com disciplinas inválidas para o padrão do conteúdo programático.
- Completar campos ausentes (tópico, disciplina, subtópico, dificuldade, fonte).
- Manter gabarito histórico das tentativas já realizadas pelos alunos.

## Distinção de Abordagem

- **Auditoria estrutural automatizada**: Verificações de campos ausentes, inválidos, duplicatas e formatação. Executada neste script.
- **Revisão jurídica efetivamente realizada**: NÃO executada. Requer verificação manual de fontes oficiais (Planalto, DOU, INSS, STF, STJ, TNU) para cada questão de Direito Previdenciário.

Não declare revisão integral quando apenas verificações automatizadas foram executadas.
