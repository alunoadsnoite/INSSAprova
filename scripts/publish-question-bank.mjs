#!/usr/bin/env node
/**
 * Publicador Central do Banco de Questões — INSSAprova
 *
 * Gera manifesto versionado e pacotes imutáveis com SHA-256 para publicação
 * no Firestore. Suporta modo dry-run para simulação e relatórios detalhados.
 *
 * Uso:
 *   node scripts/publish-question-bank.mjs [--dry-run] [--questions <arquivo>] [--output <dir>]
 *
 * Exemplos:
 *   node scripts/publish-question-bank.mjs --dry-run
 *   node scripts/publish-question-bank.mjs --output ./publish-output
 */

import { createHash } from 'node:crypto';
import { readFileSync, writeFileSync, mkdirSync, existsSync } from 'node:fs';
import { join } from 'node:path';

const QUARANTINE_IDS = new URL('./quarantined-question-ids.json', import.meta.url);
const QUARANTINE_REPORT = new URL('../audit-output/quarantine-report.json', import.meta.url);

// --- Configuração ---
const DEFAULT_QUESTIONS_FILE = 'app/src/main/assets/questions.json';
const DEFAULT_OUTPUT_DIR = './publish-output';
const PACK_SIZE = 150; // questões por pacote
const MAX_PACK_BYTES = 700_000; // limite aproximado por documento Firestore

// --- Utilitários ---

function sha256Hex(data) {
  if (typeof data === 'string') {
    return createHash('sha256').update(data, 'utf8').digest('hex');
  }
  return createHash('sha256').update(data).digest('hex');
}

function validateQuestion(q, index) {
  if (!q || typeof q !== 'object') {
    throw new Error(`Questão na posição ${index} não é um objeto válido.`);
  }
  if (!Number.isInteger(q.id) || q.id <= 0) {
    throw new Error(`Questão na posição ${index} tem ID inválido: ${q.id}`);
  }
  if (typeof q.subject !== 'string' || !q.subject.trim()) {
    throw new Error(`Questão ${q.id} tem matéria inválida.`);
  }
  if (typeof q.prompt !== 'string' || !q.prompt.trim()) {
    throw new Error(`Questão ${q.id} tem enunciado inválido.`);
  }
  if (!Array.isArray(q.options) || q.options.length < 2 || q.options.length > 10) {
    throw new Error(`Questão ${q.id} tem quantidade inválida de alternativas.`);
  }
  if (q.options.some(o => typeof o !== 'string' || !o.trim())) {
    throw new Error(`Questão ${q.id} tem alternativa vazia ou inválida.`);
  }
  if (new Set(q.options).size !== q.options.length) {
    throw new Error(`Questão ${q.id} tem alternativas duplicadas.`);
  }
  if (!Number.isInteger(q.correctIndex) || q.correctIndex < 0 || q.correctIndex >= q.options.length) {
    throw new Error(`Questão ${q.id} tem índice de gabarito inválido.`);
  }
  if (typeof q.explanation !== 'string' || !q.explanation.trim()) {
    throw new Error(`Questão ${q.id} tem explicação inválida.`);
  }
  if (typeof q.source !== 'string' || !q.source.trim()) {
    // Source é opcional: definir padrão "Autoral" se ausente
    q.source = 'Autoral';
  }
  if (q.sourceType === undefined) {
    q.sourceType = 'IMPORTADO';
  }
  if (q.active === undefined) {
    q.active = true;
  }
}

function loadQuestions(filePath) {
  const raw = readFileSync(filePath, 'utf8');
  const questions = JSON.parse(raw);

  if (!Array.isArray(questions) || questions.length === 0) {
    throw new Error('Arquivo de questões está vazio ou não é um array.');
  }
  if (questions.length > 100_000) {
    throw new Error(`Banco excede o limite de 100.000 questões: ${questions.length}`);
  }

  questions.forEach((q, i) => validateQuestion(q, i));

  // Verificar IDs duplicados
  const ids = new Set();
  for (const q of questions) {
    if (ids.has(q.id)) {
      throw new Error(`ID de questão duplicado: ${q.id}`);
    }
    ids.add(q.id);
  }

  return questions;
}

function makePacks(questions, version) {
  if (!/^[a-f0-9]{64}$/.test(version)) {
    throw new Error(`Versão do banco inválida: ${version}`);
  }

  const packs = [];
  const documents = [];
  let packIndex = 0;

  // Agrupar por subject para manter coerência temática nos pacotes
  const bySubject = new Map();
  for (const q of questions) {
    const subject = q.subject || 'Geral';
    if (!bySubject.has(subject)) {
      bySubject.set(subject, []);
    }
    bySubject.get(subject).push(q);
  }

  for (const [subject, subjectQuestions] of bySubject.entries()) {
    let part = [];
    let byteCount = 2; // [ ]

    const flush = () => {
      if (!part.length) return;
      const questionsJSON = JSON.stringify(part);
      const hash = sha256Hex(questionsJSON);
      const bytes = Buffer.byteLength(questionsJSON, 'utf8');

      const pack = {
        id: `${version.slice(0, 16)}_${String(packIndex).padStart(4, '0')}`,
        hash,
        count: part.length,
        index: packIndex,
        firstId: Math.min(...part.map(q => q.id)),
        lastId: Math.max(...part.map(q => q.id)),
        bytes,
      };

      const document = {
        packId: pack.id,
        manifestVersion: version,
        version,
        hash,
        index: packIndex,
        count: part.length,
        firstId: pack.firstId,
        lastId: pack.lastId,
        bytes,
        subject,
        questionsJSON,
      };

      packs.push(pack);
      documents.push(document);
      packIndex++;
      part = [];
      byteCount = 2;
    };

    for (const q of subjectQuestions) {
      const qBytes = Buffer.byteLength(JSON.stringify(q), 'utf8') + 1;
      if (qBytes > MAX_PACK_BYTES) {
        throw new Error(`Questão ${q.id} excede o tamanho máximo de documento Firestore.`);
      }
      if (part.length >= PACK_SIZE || byteCount + qBytes > MAX_PACK_BYTES) {
        flush();
      }
      part.push(q);
      byteCount += qBytes;
    }
    flush();
  }

  // Ordenar por índice
  packs.sort((a, b) => a.index - b.index);
  documents.sort((a, b) => a.index - b.index);

  return { packs, documents };
}

function buildManifest(packs, contentVersion, minAppVersionCode) {
  const total = packs.reduce((sum, p) => sum + p.count, 0);
  const manifestVersion = sha256Hex(
    JSON.stringify(
      packs.map(p => ({ id: p.id, hash: p.hash })),
    ),
  );

  return {
    schemaVersion: 1,
    manifestVersion,
    version: contentVersion, // para compatibilidade com clientes legados
    total,
    packCount: packs.length,
    generatedAt: new Date().toISOString(),
    minAppVersionCode,
    packs,
  };
}

function compareWithPrevious(currentQuestions, previousQuestions) {
  const currentById = new Map(currentQuestions.map(q => [q.id, q]));
  const previousById = new Map(previousQuestions.map(q => [q.id, q]));

  let newCount = 0;
  let revisedCount = 0;
  let archivedCount = 0;
  let unchangedCount = 0;

  for (const [id, q] of currentById) {
    const prev = previousById.get(id);
    if (!prev) {
      newCount++;
    } else if (JSON.stringify(q) !== JSON.stringify(prev)) {
      revisedCount++;
    } else {
      unchangedCount++;
    }
  }

  for (const id of previousById.keys()) {
    if (!currentById.has(id)) {
      archivedCount++;
    }
  }

  return {
    new: newCount,
    revised: revisedCount,
    archived: archivedCount,
    unchanged: unchangedCount,
    total: currentById.size,
    packs: 0,
    manifestVersion: '',
    contentVersion: '',
  };
}

function writeDryRunReport(outputDir, manifest, report, questions) {
  mkdirSync(outputDir, { recursive: true });

  // Manifesto
  writeFileSync(
    join(outputDir, 'questionBankManifest.json'),
    JSON.stringify(manifest, null, 2),
    'utf8',
  );

  // Relatório
  const reportText = `
# Relatório de Publicação do Banco de Questões (DRY-RUN)

Gerado em: ${new Date().toISOString()}
Versão do conteúdo: ${manifest.contentVersion}
Versão do manifesto: ${manifest.manifestVersion}
Total de questões: ${manifest.total}
Total de pacotes: ${manifest.packCount}

## Resumo

- Questões novas: ${report.new}
- Questões revisadas: ${report.revised}
- Questões arquivadas: ${report.archived}
- Questões inalteradas: ${report.unchanged}

## Pacotes

${manifest.packs.map(p => `  - ${p.id}: ${p.count} questões (IDs ${p.firstId}-${p.lastId}, hash ${p.hash.slice(0,16)}...)`).join('\n')}

## Modo DRY-RUN

Nenhum arquivo foi enviado para o Firestore. Este relatório simula a publicação.
`;
  writeFileSync(join(outputDir, 'DRY-RUN-REPORT.md'), reportText, 'utf8');

  // Metadados dos pacotes
  const packMetadata = manifest.packs.map(p => ({
    id: p.id,
    hash: p.hash,
    count: p.count,
    index: p.index,
    firstId: p.firstId,
    lastId: p.lastId,
    bytes: p.bytes,
  }));
  writeFileSync(
    join(outputDir, 'packs-metadata.json'),
    JSON.stringify(packMetadata, null, 2),
    'utf8',
  );
}

function writePublishOutput(outputDir, manifest, documents) {
  mkdirSync(outputDir, { recursive: true });

  // Manifesto
  writeFileSync(
    join(outputDir, 'questionBankManifest.json'),
    JSON.stringify(manifest, null, 2),
    'utf8',
  );

  // Pacotes individuais
  const packsDir = join(outputDir, 'questionPacks');
  mkdirSync(packsDir, { recursive: true });

  for (const doc of documents) {
    writeFileSync(
      join(packsDir, `${doc.packId}.json`),
      JSON.stringify(doc, null, 2),
      'utf8',
    );
  }

  // Índice de pacotes
  const packIndex = documents.map(d => ({
    id: d.packId,
    hash: d.hash,
    count: d.count,
    index: d.index,
    firstId: d.firstId,
    lastId: d.lastId,
    bytes: d.bytes,
    subject: d.subject,
  }));
  writeFileSync(
    join(outputDir, 'packs-index.json'),
    JSON.stringify(packIndex, null, 2),
    'utf8',
  );
}

// --- Execução principal ---

async function main() {
  const args = process.argv.slice(2);
  const dryRun = args.includes('--dry-run');
  const questionsFileIndex = args.indexOf('--questions');
  const questionsFile = questionsFileIndex >= 0 ? args[questionsFileIndex + 1] : DEFAULT_QUESTIONS_FILE;
  const outputIndex = args.indexOf('--output');
  const outputDir = outputIndex >= 0 ? args[outputIndex + 1] : DEFAULT_OUTPUT_DIR;

  console.log('========================================');
  console.log('Publicador Central do Banco de Questões');
  console.log('========================================');
  console.log(`Modo: ${dryRun ? 'DRY-RUN (simulação)' : 'PUBLICAÇÃO REAL'}`);
  console.log(`Arquivo de questões: ${questionsFile}`);
  console.log(`Diretório de saída: ${outputDir}`);
  console.log('');

  try {
    // 1. Carregar questões
    console.log('Carregando questões...');
    const source = loadQuestions(questionsFile);
    const quarantine = JSON.parse(readFileSync(QUARANTINE_IDS, 'utf8'));
    if (!Array.isArray(quarantine) || !quarantine.length || !quarantine.every(Number.isSafeInteger)) {
      throw new Error('Lista de quarentena inválida. Geração de pacotes interrompida.');
    }
    const blockedIds = new Set(quarantine);
    if (existsSync(QUARANTINE_REPORT)) {
      const report = JSON.parse(readFileSync(QUARANTINE_REPORT, 'utf8'));
      if (!Array.isArray(report) || report.some(row => !Number.isSafeInteger(row?.id))) {
        throw new Error('Relatório de quarentena inválido. Geração de pacotes interrompida.');
      }
      for (const row of report) blockedIds.add(row.id);
    }
    const questions = source.filter(row => !blockedIds.has(row.id) && !blockedIds.has(row.canonicalId));
    if (!questions.some(row => row.active)) throw new Error('Nenhuma questão ativa fora da quarentena.');
    console.log(`  ${source.length - questions.length} questões da quarentena excluídas dos novos pacotes.`);
    console.log(`  ${questions.length} questões aptas à simulação técnica. O licenciamento segue pendente.`);

    // 2. Gerar versão do conteúdo (SHA-256 do JSON completo)
    const questionsJSON = JSON.stringify(questions);
    const contentVersion = sha256Hex(questionsJSON);
    console.log(`  Versão do conteúdo: ${contentVersion}`);

    // 3. Criar pacotes
    console.log('Criando pacotes imutáveis...');
    const { packs, documents } = makePacks(questions, contentVersion);
    console.log(`  ${packs.length} pacotes criados.`);

    // 4. Construir manifesto
    const manifest = buildManifest(packs, contentVersion, 0);
    console.log(`  Versão do manifesto: ${manifest.manifestVersion}`);
    console.log(`  Total de questões no manifesto: ${manifest.total}`);

    // 5. Comparar com versão anterior (se existir)
    const previousManifestPath = join(outputDir, 'questionBankManifest.previous.json');
    let report;
    if (existsSync(previousManifestPath)) {
      const previousManifest = JSON.parse(readFileSync(previousManifestPath, 'utf8'));
      // Carregar questões anteriores dos pacotes
      const previousQuestions = [];
      for (const pack of previousManifest.packs) {
        const packFile = join(outputDir, 'questionPacks', `${pack.id}.json`);
        if (existsSync(packFile)) {
          const packData = JSON.parse(readFileSync(packFile, 'utf8'));
          previousQuestions.push(...JSON.parse(packData.questionsJSON));
        }
      }
      report = compareWithPrevious(questions, previousQuestions);
      report.packs = packs.length;
      report.manifestVersion = manifest.manifestVersion;
      report.contentVersion = contentVersion;

      console.log('');
      console.log('=== RELATÓRIO DE SINCRONIZAÇÃO ===');
      console.log(`  Questões novas: ${report.new}`);
      console.log(`  Questões revisadas: ${report.revised}`);
      console.log(`  Questões arquivadas: ${report.archived}`);
      console.log(`  Questões inalteradas: ${report.unchanged}`);
    } else {
      report = {
        new: questions.length,
        revised: 0,
        archived: 0,
        unchanged: 0,
        total: questions.length,
        packs: packs.length,
        manifestVersion: manifest.manifestVersion,
        contentVersion,
      };
      console.log('');
      console.log('=== PRIMEIRA PUBLICAÇÃO ===');
      console.log(`  ${questions.length} questões novas (primeira versão).`);
    }

    // 6. Salvar manifesto anterior para comparação futura
    if (!dryRun) {
      mkdirSync(outputDir, { recursive: true });
      if (existsSync(join(outputDir, 'questionPacks')) || existsSync(join(outputDir, 'questionBankManifest.json'))) {
        throw new Error('Use um novo diretório de saída para preservar os pacotes e manifestos existentes.');
      }
    }

    // 7. Gerar saída
    if (dryRun) {
      console.log('');
      console.log('Modo DRY-RUN: gerando relatório de simulação...');
      writeDryRunReport(outputDir, manifest, report, questions);
    } else {
      console.log('');
      console.log('Gerando arquivos de publicação...');
      writePublishOutput(outputDir, manifest, documents);
    }

    console.log('');
    console.log('========================================');
    console.log('Publicação concluída com sucesso.');
    console.log('========================================');

  } catch (error) {
    console.error('ERRO:', error instanceof Error ? error.message : String(error));
    process.exit(1);
  }
}

main();
