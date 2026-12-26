#!/usr/bin/env node
/**
 * Unificador de Bancos de Questões — INSSAprova (ETAPA 3, Fase B)
 *
 * Une os bancos Android e Web preservando:
 * - Todos os IDs únicos de ambas as plataformas
 * - Aliases históricos
 * - Metadados originais sem invenção de classificações
 * - Separação de questões com licenciamento duvidoso para auditoria
 *
 * Uso:
 *   node scripts/unify-question-banks.mjs [--android <arquivo>] [--web <arquivo>] [--output <dir>] [--dry-run]
 */

import { createHash } from 'node:crypto';
import { readFileSync, writeFileSync, mkdirSync, existsSync } from 'node:fs';
import { join } from 'node:path';

const DEFAULT_ANDROID_FILE = 'app/src/main/assets/questions.json';
const DEFAULT_WEB_FILE = '../INSSAprovaWeb-publicar/INSSAprovaWeb/seed/questions.json';
const DEFAULT_OUTPUT_DIR = './unified-bank-output';

// Licenças suspeitas que requerem auditoria editorial
const SUSPICIOUS_SOURCES = [
  'Cespe/Cebraspe',
  'CESPE/Cebraspe',
  'FCC',
  'FGV',
  'VUNESP',
  'Consulplan',
  'IADES',
  'Banca não informada',
];

function sha256Hex(data) {
  return createHash('sha256').update(data, 'utf8').digest('hex');
}

function isSuspiciousSource(source) {
  if (!source) return false;
  return SUSPICIOUS_SOURCES.some(s => source.toLowerCase().includes(s.toLowerCase()));
}

function loadQuestions(filePath) {
  const raw = readFileSync(filePath, 'utf8');
  const questions = JSON.parse(raw);
  if (!Array.isArray(questions)) {
    throw new Error(`Arquivo ${filePath} não contém um array de questões.`);
  }
  return questions;
}

function loadAliases(filePath) {
  const raw = readFileSync(filePath, 'utf8');
  const data = JSON.parse(raw);
  if (!Array.isArray(data)) return [];
  return data.map(entry => ({
    id: entry[0],
    targetId: entry[1],
    originalPrompt: entry[2],
    optionOrder: entry[3],
  }));
}

function unifyBanks(androidQuestions, webQuestions, aliases) {
  const androidById = new Map(androidQuestions.map(q => [q.id, q]));
  const webById = new Map(webQuestions.map(q => [q.id, q]));

  const androidIds = new Set(androidById.keys());
  const webIds = new Set(webById.keys());

  const sharedIds = [...androidIds].filter(id => webIds.has(id));
  const androidOnlyIds = [...androidIds].filter(id => !webIds.has(id));
  const webOnlyIds = [...webIds].filter(id => !androidIds.has(id));

  // Verificar aliases
  const aliasTargets = new Set(aliases.map(a => a.targetId));
  const missingTargets = [...aliasTargets].filter(t => !androidById.has(t) && !webById.has(t));

  // Detectar divergências de metadados em questões compartilhadas
  let metadataDiffs = 0;
  const diffDetails = [];

  for (const id of sharedIds) {
    const aq = androidById.get(id);
    const wq = webById.get(id);

    const fields = ['subject', 'topic', 'discipline', 'subtopic', 'difficulty', 'source', 'legalReference'];
    for (const field of fields) {
      if (aq[field] !== wq[field]) {
        metadataDiffs++;
        diffDetails.push({ id, field, android: aq[field], web: wq[field] });
      }
    }
  }

  // Construir banco unificado
  const unified = [];
  const seenIds = new Set();

  // 1. Questões compartilhadas: usar a versão Web como base
  for (const id of sharedIds.sort((a, b) => a - b)) {
    const aq = androidById.get(id);
    const wq = webById.get(id);

    const unifiedQ = { ...wq };

    if (!wq.source && aq.source) {
      unifiedQ.source = aq.source;
    }
    if (!wq.difficulty && aq.difficulty) {
      unifiedQ.difficulty = aq.difficulty;
    }

    unified.push(unifiedQ);
    seenIds.add(id);
  }

  // 2. Questões exclusivas do Android
  for (const id of androidOnlyIds.sort((a, b) => a - b)) {
    unified.push(androidById.get(id));
    seenIds.add(id);
  }

  // 3. Questões exclusivas do Web
  for (const id of webOnlyIds.sort((a, b) => a - b)) {
    unified.push(webById.get(id));
    seenIds.add(id);
  }

  // Ordenar por ID
  unified.sort((a, b) => a.id - b.id);

  const suspiciousCount = unified.filter(q => isSuspiciousSource(q.source)).length;

  const report = {
    androidCount: androidQuestions.length,
    webCount: webQuestions.length,
    sharedCount: sharedIds.length,
    androidOnlyCount: androidOnlyIds.length,
    webOnlyCount: webOnlyIds.length,
    totalUnified: unified.length,
    suspiciousCount,
    metadataDiffs,
    aliasCount: aliases.length,
    aliasTargetsMissing: missingTargets,
  };

  return { unified, report, diffDetails };
}

function writeDryRunReport(outputDir, unified, report, diffDetails, aliases) {
  mkdirSync(outputDir, { recursive: true });

  // Banco unificado completo
  writeFileSync(
    join(outputDir, 'questions-unified.json'),
    JSON.stringify(unified, null, 2),
    'utf8',
  );

  // Relatório
  let reportText = `
# Relatório de Unificação de Bancos de Questões (DRY-RUN)

Gerado em: ${new Date().toISOString()}

## Resumo

| Métrica | Valor |
|---------|-------|
| Questões no Android | ${report.androidCount} |
| Questões no Web | ${report.webCount} |
| Questões compartilhadas | ${report.sharedCount} |
| Exclusivas do Android | ${report.androidOnlyCount} |
| Exclusivas do Web | ${report.webOnlyCount} |
| **Total unificado** | **${report.totalUnified}** |
| Questões com licenciamento duvidoso | ${report.suspiciousCount} |
| Diferenças de metadados | ${report.metadataDiffs} |
| Aliases históricos | ${report.aliasCount} |
| Targets de alias ausentes | ${report.aliasTargetsMissing.length} |

## Questões com Licenciamento Duvidoso (${report.suspiciousCount})

Estas questões requerem auditoria editorial antes de serem incluídas no banco oficial:
`.trim();

  const suspicious = unified.filter(q => isSuspiciousSource(q.source));
  for (const q of suspicious.slice(0, 50)) {
    reportText += `
- ID ${q.id}: ${q.subject} - "${(q.prompt || '').slice(0, 80)}..." (fonte: ${q.source || 'não informada'})`;
  }

  if (suspicious.length > 50) {
    reportText += `\n... e mais ${suspicious.length - 50} questões.`;
  }

  reportText += `

## Diferenças de Metadados (${report.metadataDiffs})

As seguintes questões compartilhadas têm metadados divergentes entre Android e Web:

`;

  for (const diff of diffDetails.slice(0, 50)) {
    reportText += `- ID ${diff.id}: ${diff.field} = Android: "${diff.android}" | Web: "${diff.web}"\n`;
  }

  if (diffDetails.length > 50) {
    reportText += `\n... e mais ${diffDetails.length - 50} diferenças.\n`;
  }

  reportText += `
## Aliases Históricos

Total de aliases: ${report.aliasCount}
Targets ausentes nos bancos: ${report.aliasTargetsMissing.length}

${report.aliasTargetsMissing.length > 0 ? 'IDs ausentes: ' + report.aliasTargetsMissing.join(', ') : 'Todos os targets de alias existem nos bancos.'}

## Modo DRY-RUN

Nenhum arquivo foi enviado para o Firebase. Este relatório simula a unificação e publicação.
`;

  writeFileSync(join(outputDir, 'UNIFICATION-REPORT.md'), reportText, 'utf8');

  // Metadados para o publicador
  const unifiedJSON = JSON.stringify(unified);
  const contentVersion = createHash('sha256').update(unifiedJSON).digest('hex');

  const manifest = {
    schemaVersion: 1,
    manifestVersion: sha256Hex(JSON.stringify(unified.map(q => ({ id: q.id })))),
    version: contentVersion,
    total: unified.length,
    packCount: Math.ceil(unified.length / 150),
    generatedAt: new Date().toISOString(),
    minAppVersionCode: 0,
    packs: [],
  };

  writeFileSync(
    join(outputDir, 'unified-manifest.json'),
    JSON.stringify(manifest, null, 2),
    'utf8',
  );

  console.log(`
========================================
UNIFICAÇÃO CONCLUÍDA (DRY-RUN)
========================================
Total unificado: ${report.totalUnified} questões
Pacotes estimados: ${manifest.packCount}
Versão do conteúdo: ${contentVersion}
Relatório: ${join(outputDir, 'UNIFICATION-REPORT.md')}
Banco unificado: ${join(outputDir, 'questions-unified.json')}
`);
}

// --- Execução principal ---

async function main() {
  const args = process.argv.slice(2);
  const dryRun = args.includes('--dry-run');
  const androidIndex = args.indexOf('--android');
  const androidFile = androidIndex >= 0 ? args[androidIndex + 1] : DEFAULT_ANDROID_FILE;
  const webIndex = args.indexOf('--web');
  const webFile = webIndex >= 0 ? args[webIndex + 1] : DEFAULT_WEB_FILE;
  const outputIndex = args.indexOf('--output');
  const outputDir = outputIndex >= 0 ? args[outputIndex + 1] : DEFAULT_OUTPUT_DIR;

  console.log('========================================');
  console.log('Unificador de Bancos de Questões');
  console.log('========================================');
  console.log(`Modo: ${dryRun ? 'DRY-RUN (simulação)' : 'GERAÇÃO DE ARQUIVOS'}`);
  console.log(`Android: ${androidFile}`);
  console.log(`Web: ${webFile}`);
  console.log(`Saída: ${outputDir}`);
  console.log('');

  try {
    const androidQuestions = loadQuestions(androidFile);
    const webQuestions = loadQuestions(webFile);
    const aliases = existsSync(ALIASES_FILE) ? loadAliases(ALIASES_FILE) : [];

    console.log(`Android: ${androidQuestions.length} questões carregadas.`);
    console.log(`Web: ${webQuestions.length} questões carregadas.`);
    console.log(`Aliases: ${aliases.length} entradas carregadas.`);
    console.log('');

    const { unified, report, diffDetails } = unifyBanks(androidQuestions, webQuestions, aliases);

    writeDryRunReport(outputDir, unified, report, diffDetails, aliases);

  } catch (error) {
    console.error('ERRO:', error instanceof Error ? error.message : String(error));
    if (error instanceof Error && error.stack) {
      console.error('Stack:', error.stack.split('\n').slice(0, 5).join('\n'));
    }
    process.exit(1);
  }
}

main();
