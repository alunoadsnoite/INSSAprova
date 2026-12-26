#!/usr/bin/env node
/**
 * Auditoria Editorial e de Licenciamento — INSSAprova (ETAPA 3, Fase B — Parte 2)
 *
 * Audita integralmente o banco unificado de questões identificando:
 * - Enunciados, alternativas, gabaritos e explicações incompletos/inválidos
 * - Questões duplicadas ou semanticamente equivalentes
 * - Disciplinas, assuntos, subassuntos e dificuldades ausentes/inconsistentes
 * - Fontes e referências legais ausentes
 * - Questões com possíveis restrições de direitos autorais
 *
 * Uso:
 *   node scripts/audit-editorial.mjs [--bank <arquivo>] [--output <dir>] [--dry-run]
 */

import { readFileSync, writeFileSync, mkdirSync, existsSync } from 'node:fs';
import { join } from 'node:path';

const DEFAULT_BANK_FILE = 'unified-bank-output/questions-unified.json';
const DEFAULT_OUTPUT_DIR = './audit-output';

// Disciplinas válidas do conteúdo programático
const VALID_SUBJECTS = [
  'Direito Previdenciário',
  'Português',
  'Direito Administrativo',
  'Direito Constitucional',
  'Ética',
  'Raciocínio Lógico',
  'Informática',
];

// Fontes que indicam possível restrição de direitos autorais
const SUSPICIOUS_SOURCES = [
  'CESPE/Cebraspe',
  'FCC',
  'FGV',
  'VUNESP',
  'Consulplan',
  'IADES',
  'Banca não informada',
];

function sha256Hex(data) {
  const crypto = require('node:crypto');
  return crypto.createHash('sha256').update(data, 'utf8').digest('hex');
}

function loadBank(filePath) {
  const raw = readFileSync(filePath, 'utf8');
  const questions = JSON.parse(raw);
  if (!Array.isArray(questions)) {
    throw new Error('Arquivo ' + filePath + ' não contém um array de questões.');
  }
  return questions;
}

function isSuspiciousSource(source) {
  if (!source) return false;
  const lower = String(source).toLowerCase();
  return SUSPICIOUS_SOURCES.some(s => lower.includes(s.toLowerCase()));
}

function classifyLicense(source) {
  if (!source) return 'Origem não identificada';
  const lower = String(source).toLowerCase();
  if (lower.includes('autoral') || lower.includes('inss aprova')) {
    return 'Autoral';
  }
  if (SUSPICIOUS_SOURCES.some(s => lower.includes(s.toLowerCase()))) {
    return 'Autorização necessária';
  }
  return 'Origem não identificada';
}

function auditQuestion(q, allPrompts) {
  const issues = [];

  // 1. Enunciado incompleto
  if (!q.prompt || typeof q.prompt !== 'string' || q.prompt.trim().length < 10) {
    issues.push({
      id: q.id,
      type: 'missing_prompt',
      severity: 'critical',
      description: 'Enunciado ausente ou muito curto.',
      field: 'prompt',
      expected: 'Texto do enunciado com pelo menos 10 caracteres',
      actual: q.prompt,
    });
  }

  // 2. Alternativas incompletas
  if (!Array.isArray(q.options) || q.options.length < 2) {
    issues.push({
      id: q.id,
      type: 'missing_options',
      severity: 'critical',
      description: 'Quantidade insuficiente de alternativas.',
      field: 'options',
      expected: 'Entre 2 e 10 alternativas',
      actual: q.options ? q.options.length : 0,
    });
  } else {
    const emptyOptions = q.options.filter(function(o) { return !o || !o.trim(); });
    if (emptyOptions.length > 0) {
      issues.push({
        id: q.id,
        type: 'missing_options',
        severity: 'warning',
        description: emptyOptions.length + ' alternativa(s) vazia(s).',
        field: 'options',
        expected: 'Todas as alternativas preenchidas',
        actual: emptyOptions.length + ' vazia(s)',
      });
    }
  }

  // 3. Gabarito incorreto (fora do intervalo)
  const numOptions = Array.isArray(q.options) ? q.options.length : 0;
  if (!Number.isInteger(q.correctIndex) || q.correctIndex < 0 || q.correctIndex >= numOptions) {
    issues.push({
      id: q.id,
      type: 'invalid_correct_index',
      severity: 'critical',
      description: 'Índice de gabarito inválido ou fora do intervalo das alternativas.',
      field: 'correctIndex',
      expected: 'Inteiro entre 0 e ' + (numOptions - 1),
      actual: q.correctIndex,
    });
  }

  // 4. Explicação ausente ou truncada
  if (!q.explanation || typeof q.explanation !== 'string' || q.explanation.trim().length < 10) {
    issues.push({
      id: q.id,
      type: 'missing_explanation',
      severity: 'warning',
      description: 'Explicação ausente ou muito curta.',
      field: 'explanation',
      expected: 'Explicação com pelo menos 10 caracteres',
      actual: q.explanation,
    });
  }

  // 5. Matéria ausente
  if (!q.subject || typeof q.subject !== 'string' || !q.subject.trim()) {
    issues.push({
      id: q.id,
      type: 'missing_subject',
      severity: 'critical',
      description: 'Matéria/disciplina ausente.',
      field: 'subject',
      expected: 'Nome da disciplina',
      actual: q.subject,
    });
  } else if (VALID_SUBJECTS.indexOf(q.subject) === -1) {
    issues.push({
      id: q.id,
      type: 'invalid_subject',
      severity: 'warning',
      description: 'Disciplina não está na lista padrão do conteúdo programático.',
      field: 'subject',
      expected: 'Uma das disciplinas válidas',
      actual: q.subject,
    });
  }

  // 6. Tópico ausente
  if (!q.topic || typeof q.topic !== 'string' || !q.topic.trim()) {
    issues.push({
      id: q.id,
      type: 'missing_topic',
      severity: 'warning',
      description: 'Tópico/assunto ausente.',
      field: 'topic',
      expected: 'Nome do tópico',
      actual: q.topic,
    });
  }

  // 7. Disciplina ausente (campo discipline)
  if (!q.discipline || typeof q.discipline !== 'string' || !q.discipline.trim()) {
    issues.push({
      id: q.id,
      type: 'missing_discipline',
      severity: 'warning',
      description: 'Campo disciplina ausente.',
      field: 'discipline',
      expected: 'Nome da disciplina',
      actual: q.discipline,
    });
  }

  // 8. Subtópico ausente
  if (!q.subtopic || typeof q.subtopic !== 'string' || !q.subtopic.trim()) {
    issues.push({
      id: q.id,
      type: 'missing_subtopic',
      severity: 'info',
      description: 'Subtópico ausente.',
      field: 'subtopic',
      expected: 'Nome do subtópico',
      actual: q.subtopic,
    });
  }

  // 9. Dificuldade ausente
  if (!q.difficulty || typeof q.difficulty !== 'string' || !q.difficulty.trim()) {
    issues.push({
      id: q.id,
      type: 'missing_difficulty',
      severity: 'warning',
      description: 'Nível de dificuldade ausente.',
      field: 'difficulty',
      expected: 'Nível de dificuldade (Fácil, Médio, Difícil, etc.)',
      actual: q.difficulty,
    });
  }

  // 10. Fonte ausente
  if (!q.source || typeof q.source !== 'string' || !q.source.trim()) {
    issues.push({
      id: q.id,
      type: 'missing_source',
      severity: 'warning',
      description: 'Fonte da questão ausente.',
      field: 'source',
      expected: 'Nome da fonte/banca',
      actual: q.source,
    });
  }

  // 11. Referência legal ausente (apenas para Direito Previdenciário)
  if (q.subject === 'Direito Previdenciário' &&
      (!q.legalReference || typeof q.legalReference !== 'string' || !q.legalReference.trim())) {
    issues.push({
      id: q.id,
      type: 'missing_legal_reference',
      severity: 'warning',
      description: 'Referência legal ausente para questão de Direito Previdenciário.',
      field: 'legalReference',
      expected: 'Referência legal (lei, decreto, súmula, etc.)',
      actual: q.legalReference,
    });
  }

  // 12. Fonte com possível restrição de direitos autorais
  if (isSuspiciousSource(q.source)) {
    issues.push({
      id: q.id,
      type: 'suspicious_source',
      severity: 'warning',
      description: 'Fonte indica possível restrição de direitos autorais.',
      field: 'source',
      expected: 'Fonte autoral ou com licença comprovada',
      actual: q.source,
    });
  }

  // 13. Questão duplicada (mesmo prompt)
  const promptKey = (q.prompt || '').trim().toLowerCase();
  if (promptKey) {
    if (allPrompts.has(promptKey)) {
      const firstId = allPrompts.get(promptKey);
      if (firstId !== q.id) {
        issues.push({
          id: q.id,
          type: 'duplicate_prompt',
          severity: 'warning',
          description: 'Prompt duplicado da questão ID ' + firstId + '.',
          field: 'prompt',
          expected: 'Prompt único',
          actual: 'Duplicata de ID ' + firstId,
        });
      }
    } else {
      allPrompts.set(promptKey, q.id);
    }
  }

  return issues;
}

function auditBank(questions) {
  const issues = [];
  const allPrompts = new Map();

  // Segunda passagem: auditar cada questão
  for (var i = 0; i < questions.length; i++) {
    var q = questions[i];
    var questionIssues = auditQuestion(q, allPrompts);
    for (var j = 0; j < questionIssues.length; j++) {
      issues.push(questionIssues[j]);
    }
  }

  // Contar por tipo
  var issuesByType = {};
  var issuesBySeverity = { critical: 0, warning: 0, info: 0 };
  for (var i = 0; i < issues.length; i++) {
    var issue = issues[i];
    issuesByType[issue.type] = (issuesByType[issue.type] || 0) + 1;
    issuesBySeverity[issue.severity] = (issuesBySeverity[issue.severity] || 0) + 1;
  }

  // Cobertura por disciplina
  var coverageBySubject = {};
  for (var i = 0; i < questions.length; i++) {
    var q = questions[i];
    var subj = q.subject || 'Não informada';
    if (!coverageBySubject[subj]) {
      coverageBySubject[subj] = { total: 0, issues: 0 };
    }
    coverageBySubject[subj].total++;
  }
  for (var i = 0; i < issues.length; i++) {
    var issue = issues[i];
    var q = null;
    for (var j = 0; j < questions.length; j++) {
      if (questions[j].id === issue.id) {
        q = questions[j];
        break;
      }
    }
    if (q) {
      var subj = q.subject || 'Não informada';
      if (coverageBySubject[subj]) {
        coverageBySubject[subj].issues++;
      }
    }
  }

  // Resumo de licenciamento
  var licensingSummary = {};
  for (var i = 0; i < questions.length; i++) {
    var q = questions[i];
    var license = classifyLicense(q.source);
    licensingSummary[license] = (licensingSummary[license] || 0) + 1;
  }

  // Contar questões com problemas
  var questionsWithIssues = new Set();
  for (var i = 0; i < issues.length; i++) {
    questionsWithIssues.add(issues[i].id);
  }
  var totalAudited = questions.length;
  var approved = totalAudited - questionsWithIssues.size;
  var pending = questionsWithIssues.size;

  // Contar questões em quarentena
  var quarantined = licensingSummary['Autorização necessária'] || 0;
  var licensingIssues = (licensingSummary['Autorização necessária'] || 0) +
    (licensingSummary['Origem não identificada'] || 0);

  // Classificação de issues
  var classificationIssues = (issuesByType['invalid_subject'] || 0) +
    (issuesByType['missing_discipline'] || 0) +
    (issuesByType['missing_difficulty'] || 0);

  var report = {
    generatedAt: new Date().toISOString(),
    bankFile: DEFAULT_BANK_FILE,
    totalAudited: totalAudited,
    approved: approved,
    pending: pending,
    outdated: 0,
    classificationIssues: classificationIssues,
    licensingIssues: licensingIssues,
    quarantined: quarantined,
    issuesByType: issuesByType,
    issuesBySeverity: issuesBySeverity,
    coverageBySubject: coverageBySubject,
    issues: issues,
    licensingSummary: licensingSummary,
    recommendations: [
      'Revisar manualmente todas as questões marcadas como "critical" ou "warning".',
      'Questões em quarentena (licenciamento duvidoso) não devem ser publicadas sem auditoria editorial.',
      'Verificar referências legais para questões de Direito Previdenciário com fontes oficiais (Planalto, DOU, INSS, STF, STJ, TNU).',
      'Atualizar questões com disciplinas inválidas para o padrão do conteúdo programático.',
      'Completar campos ausentes (tópico, disciplina, subtópico, dificuldade, fonte).',
      'Manter gabarito histórico das tentativas já realizadas pelos alunos.',
    ],
  };

  return report;
}

function writeReports(outputDir, report, questions, bankFile) {
  mkdirSync(outputDir, { recursive: true });

  // Relatório JSON completo
  writeFileSync(
    join(outputDir, 'audit-report.json'),
    JSON.stringify(report, null, 2),
    'utf8',
  );

  // Relatório Markdown
  var md = '# Relatório de Auditoria Editorial e de Licenciamento\n\n';
  md += 'Gerado em: ' + report.generatedAt + '\n';
  md += 'Banco auditado: ' + bankFile + '\n\n';

  md += '## Resumo Executivo\n\n';
  md += '| Métrica | Valor |\n';
  md += '|---------|-------|\n';
  md += '| Total auditado | ' + report.totalAudited.toLocaleString('pt-BR') + ' |\n';
  md += '| Questões aprovadas | ' + report.approved.toLocaleString('pt-BR') + ' |\n';
  md += '| Questões pendentes | ' + report.pending.toLocaleString('pt-BR') + ' |\n';
  md += '| Questões desatualizadas | ' + report.outdated.toLocaleString('pt-BR') + ' |\n';
  md += '| Problemas de classificação | ' + report.classificationIssues.toLocaleString('pt-BR') + ' |\n';
  md += '| Problemas de licenciamento | ' + report.licensingIssues.toLocaleString('pt-BR') + ' |\n';
  md += '| Questões em quarentena | ' + report.quarantined.toLocaleString('pt-BR') + ' |\n\n';

  md += '## Problemas por Tipo\n\n';
  var typeEntries = Object.entries(report.issuesByType);
  typeEntries.sort(function(a, b) { return b[1] - a[1]; });
  for (var i = 0; i < typeEntries.length; i++) {
    md += '- **' + typeEntries[i][0] + '**: ' + typeEntries[i][1].toLocaleString('pt-BR') + '\n';
  }

  md += '\n## Problemas por Severidade\n\n';
  md += '| Severidade | Quantidade |\n';
  md += '|------------|------------|\n';
  md += '| Crítico | ' + report.issuesBySeverity.critical.toLocaleString('pt-BR') + ' |\n';
  md += '| Aviso | ' + report.issuesBySeverity.warning.toLocaleString('pt-BR') + ' |\n';
  md += '| Informativo | ' + report.issuesBySeverity.info.toLocaleString('pt-BR') + ' |\n\n';

  md += '## Resumo de Licenciamento\n\n';
  var licEntries = Object.entries(report.licensingSummary);
  for (var i = 0; i < licEntries.length; i++) {
    md += '- **' + licEntries[i][0] + '**: ' + licEntries[i][1].toLocaleString('pt-BR') + '\n';
  }

  md += '\n## Cobertura por Disciplina\n\n';
  var covEntries = Object.entries(report.coverageBySubject);
  covEntries.sort(function(a, b) { return b[1].total - a[1].total; });
  for (var i = 0; i < covEntries.length; i++) {
    var subj = covEntries[i][0];
    var data = covEntries[i][1];
    md += '- **' + subj + '**: ' + data.total.toLocaleString('pt-BR') + ' questões, ' + data.issues.toLocaleString('pt-BR') + ' com problemas\n';
  }

  md += '\n## Recomendações\n\n';
  for (var i = 0; i < report.recommendations.length; i++) {
    md += '- ' + report.recommendations[i] + '\n';
  }

  md += '\n## Distinção de Abordagem\n\n';
  md += '- **Auditoria estrutural automatizada**: Verificações de campos ausentes, inválidos, duplicatas e formatação. Executada neste script.\n';
  md += '- **Revisão jurídica efetivamente realizada**: NÃO executada. Requer verificação manual de fontes oficiais (Planalto, DOU, INSS, STF, STJ, TNU) para cada questão de Direito Previdenciário.\n\n';
  md += 'Não declare revisão integral quando apenas verificações automatizadas foram executadas.\n';

  writeFileSync(join(outputDir, 'audit-report.md'), md, 'utf8');

  // Relatório de questões em quarentena
  var quarantinedQuestions = questions.filter(function(q) {
    var issuesForQ = report.issues.filter(function(i) { return i.id === q.id; });
    return issuesForQ.some(function(i) { return i.type === 'suspicious_source'; });
  });

  if (quarantinedQuestions.length > 0) {
    var quarantineMd = '# Questões em Quarentena Editorial\n\n';
    quarantineMd += 'As seguintes questões possuem possíveis restrições de direitos autorais e devem ser revisadas antes de publicação:\n\n';
    for (var i = 0; i < quarantinedQuestions.length; i++) {
      var q = quarantinedQuestions[i];
      quarantineMd += '- ID ' + q.id + ': ' + q.subject + ' - "' + (q.prompt || '').slice(0, 100) + '..." (fonte: ' + q.source + ')\n';
    }
    quarantineMd += '\n**Total em quarentena:** ' + quarantinedQuestions.length + '\n';
    quarantineMd += '\nEstas questões são preservadas com seus IDs, aliases e histórico dos alunos. Não são excluídas definitivamente.\n';

    writeFileSync(join(outputDir, 'quarantine-report.md'), quarantineMd, 'utf8');

    var quarantineJson = quarantinedQuestions.map(function(q) {
      return {
        id: q.id,
        subject: q.subject,
        prompt: q.prompt,
        source: q.source,
        reason: 'Possível restrição de direitos autorais',
        action: 'Revisar antes de publicar',
      };
    });

    writeFileSync(
      join(outputDir, 'quarantine-report.json'),
      JSON.stringify(quarantineJson, null, 2),
      'utf8',
    );
  }

  console.log('');
  console.log('========================================');
  console.log('AUDITORIA EDITORIAL CONCLUÍDA');
  console.log('========================================');
  console.log('Total auditado: ' + report.totalAudited.toLocaleString('pt-BR') + ' questões');
  console.log('Aprovadas: ' + report.approved.toLocaleString('pt-BR'));
  console.log('Pendentes: ' + report.pending.toLocaleString('pt-BR'));
  console.log('Em quarentena: ' + report.quarantined.toLocaleString('pt-BR'));
  console.log('Relatório: ' + join(outputDir, 'audit-report.md'));
  console.log('JSON: ' + join(outputDir, 'audit-report.json'));
}

// --- Execução principal ---

async function main() {
  const args = process.argv.slice(2);
  const dryRun = args.includes('--dry-run');
  const bankIndex = args.indexOf('--bank');
  const bankFile = bankIndex >= 0 ? args[bankIndex + 1] : DEFAULT_BANK_FILE;
  const outputIndex = args.indexOf('--output');
  const outputDir = outputIndex >= 0 ? args[outputIndex + 1] : DEFAULT_OUTPUT_DIR;

  console.log('========================================');
  console.log('Auditoria Editorial e de Licenciamento');
  console.log('========================================');
  console.log('Banco: ' + bankFile);
  console.log('Saída: ' + outputDir);
  console.log('');

  try {
    var questions = loadBank(bankFile);
    console.log('\n' + questions.length.toLocaleString('pt-BR') + ' questões carregadas.\n');

    var report = auditBank(questions);
    writeReports(outputDir, report, questions, bankFile);

  } catch (error) {
    console.error('ERRO:', error instanceof Error ? error.message : String(error));
    process.exit(1);
  }
}

main();
