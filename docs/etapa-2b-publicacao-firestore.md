# Etapa 2B — publicação do banco incremental (proposta separada)

Este documento é apenas uma proposta de publicação para o Firebase/Firestore.
Nenhuma alteração foi feita em `INSSAprovaWeb`, nas regras publicadas ou no
projeto Firebase. A publicação depende de autorização explícita.

## 1. Formato publicado

### 1.1 Manifesto

Documento: `config/questionBankManifest`

```json
{
  "schemaVersion": 1,
  "manifestVersion": "<sha256 de 64 caracteres>",
  "version": "<mesmo valor de manifestVersion, para clientes antigos>",
  "total": 11829,
  "packCount": 79,
  "generatedAt": "<timestamp>",
  "minAppVersionCode": 0,
  "packs": [
    {
      "id": "p001",
      "hash": "<sha256 do questionsJSON>",
      "count": 150,
      "index": 0,
      "firstId": 1,
      "lastId": 150,
      "bytes": 123456
    }
  ]
}
```

Regras de integridade verificadas pelo aplicativo:

- `manifestVersion` e `version` têm 64 caracteres hexadecimais;
- `schemaVersion == 1`;
- `sum(packs[].count) == total`;
- `packs.length == packCount`;
- `packCount <= total`, `packCount <= 1000`, `total <= 100000`;
- cada `id` é único e usa apenas `[A-Za-z0-9._-]`;
- cada `index` é único e está em `0 until packCount`;
- cada `hash` tem 64 hexadecimais;
- `firstId`/`lastId` são exatamente o menor/maior ID do pacote;
- `minAppVersionCode <= versionCode` do APK.

### 1.2 Pacotes

Documento: `questionPacks/{id}_{hash}`

```json
{
  "packId": "p001",
  "manifestVersion": "<sha256 do manifesto>",
  "version": "<mesmo valor de manifestVersion, para clientes antigos>",
  "hash": "<sha256 do questionsJSON>",
  "index": 0,
  "count": 150,
  "firstId": 1,
  "lastId": 150,
  "bytes": 123456,
  "subject": "Direito Previdenciário",
  "questionsJSON": "[...]"
}
```

`id` é estável entre versões; `hash` torna o documento imutável. O mesmo
`questionsJSON` publicado novamente gera o mesmo `hash` e o mesmo documento.

O `hash` deve ser calculado sobre os bytes UTF-8 exatos de `questionsJSON`, sem
normalizar, reordenar ou reserializar o JSON depois do cálculo.

### 1.3 Compatibilidade com clientes antigos

O publicador deve continuar mantendo:

- `config/questionBank` com `version`, `total`, `packCount`;
- os mesmos pacotes com `version`, `subject`, `index`, `count`,
  `questionsJSON`, consultáveis por `whereEqualTo("version", version)`.

Para clientes antigos, `version` deve ser igual ao `manifestVersion`. Assim a
consulta legada continua retornando exatamente `packCount` documentos.

Não remova os documentos legados até que a versão mínima instalada deixe de
usar a consulta por `version`.

## 2. Proposta de regras do Firestore

As regras abaixo são uma proposta. Aplique somente depois de revisar e testar
em um projeto de homologação.

```js
function validManifest(d) {
  return d.keys().hasOnly([
      'schemaVersion','manifestVersion','version','total','packCount',
      'generatedAt','minAppVersionCode','packs'
    ])
    && d.schemaVersion == 1
    && d.manifestVersion is string
    && d.manifestVersion.matches('^[a-f0-9]{64}$')
    && d.version == d.manifestVersion
    && d.total is int && d.total > 0 && d.total <= 100000
    && d.packCount is int && d.packCount > 0 && d.packCount <= 1000
    && d.packCount <= d.total
    && d.generatedAt is timestamp
    && d.minAppVersionCode is int && d.minAppVersionCode >= 0
    && d.packs is list
    && d.packs.size() == d.packCount;
}

function validPack(d) {
  return d.keys().hasOnly([
      'version','subject','index','count','questionsJSON',
      'packId','hash','manifestVersion','firstId','lastId','bytes'
    ])
    && d.version is string
    && d.version.matches('^[a-f0-9]{64}$')
    && d.subject is string
    && d.index is int && d.index >= 0
    && d.count is int && d.count > 0 && d.count <= 150
    && d.questionsJSON is string && d.questionsJSON.size() <= 850000
    // Campos novos são opcionais para não quebrar o publicador legado.
    && (d.hash == null ||
        (d.hash is string && d.hash.matches('^[a-f0-9]{64}$')))
    && (d.manifestVersion == null || d.manifestVersion == d.version)
    && (d.packId == null ||
        (d.packId is string && d.packId.size() > 0 && d.packId.size() <= 64))
    && (d.firstId == null || (d.firstId is int && d.firstId > 0))
    && (d.lastId == null ||
        (d.lastId is int && d.lastId >= d.firstId))
    && (d.bytes == null || (d.bytes is int && d.bytes >= 0));
}

match /config/questionBankManifest {
  allow get: if admin() || paid();
  allow create, update: if admin() && validManifest(request.resource.data);
  allow list, delete: if false;
}

match /questionPacks/{pack} {
  // Mantém leitura já existente e aceita o formato novo na escrita.
  allow get, list: if admin() || paid();
  allow create, update: if admin() && validPack(request.resource.data);
  allow delete: if admin();
}
```

Observação: as regras atuais de `questionPacks` aceitam apenas
`version,subject,index,count,questionsJSON`. Por isso a atualização de regras
precisa ser publicada **antes** de o publicador gravar os campos novos. A
leitura dos clientes atuais não é afetada.

## 3. Custo de leitura das regras

A função `paid()` atual faz `exists()` e até duas chamadas `get()` no mesmo
documento de `entitlements/{uid}`. O Firestore pode resolver leituras repetidas
do mesmo documento dentro de uma única avaliação de regras com cache, mas isso
não deve ser tratado como garantia. A estimativa abaixo cobre os dois cenários.

Cenário por verificação (a cada 6 h, no máximo 4 por dia por usuário):

| Item | Melhor caso | Pior caso |
|---|---:|---:|
| Manifesto (`get`) | 1 | 1 |
| Entitlement via `paid()` | 1 | 3 |
| Total por verificação | 2 | 4 |
| Total por dia (4 verificações) | 8 | 16 |

Com 1.000 usuários ativos: **8.000 a 16.000 leituras/dia** só para verificar
versão. O download de pacotes ocorre apenas quando o hash muda: cada pacote
alterado custa mais 1 leitura do pacote + 1 a 3 do entitlement.

No plano Spark, o limite gratuito histórico é de 50.000 leituras/dia. A
estimativa acima cabe no limite, mas deve ser reavaliada com o número real de
usuários e com a frequência de abertura do aplicativo. Não há uso de Blaze,
Cloud Functions ou serviços pagos nesta etapa.

### Limites gratuitos do plano Spark (consultar no console Firebase)

| Recurso | Limite gratuito (Spark) |
|---|---|
| Armazenamento | 1 GiB |
| Leituras de documentos | 50.000/dia |
| Gravações de documentos | 20.000/dia |
| Transferência de saída (egress) | 1 GiB/mês |

O banco de perguntas tem cerca de 11.800 questões. Cada pacote tem até 150
questões e o `questionsJSON` tem no máximo ~850 KiB por regra de validação. Com
79 pacotes de 150 questões, o tamanho total do banco está na ordem de alguns
dezenas de MiB, bem abaixo do limite de 1 GiB de armazenamento do Spark.

Como os pacotes são content-addressados (imutáveis), cada nova versão do banco
gera novos documentos em vez de sobrescrever os antigos. O publicador deve
controlar o número de versões mantidas para não exceder o limite de armazenamento
(veja a seção 6).

Opcionalmente, uma versão futura de `paid()` pode fazer uma única leitura e
reutilizar o resultado, reduzindo o pior caso. Isso deve ser medido em
homologação antes de alterar as regras de produção.

## 4. Ordem de publicação

1. Publicar as regras com o novo `config/questionBankManifest` e o formato
   ampliado de `questionPacks`.
2. Publicar os pacotes content-addressed e o manifesto.
3. Manter `config/questionBank` e os campos legados nos pacotes.
4. Validar em aparelho real:
   - instalação limpa baixa o banco;
   - atualização de versão baixa só pacotes alterados;
   - modo avião mantém o banco local;
   - sessão em andamento adia a aplicação;
   - conta trocada cancela a sincronização;
   - histórico, XP, níveis, favoritos, anotações e revisões permanecem.
5. Só depois avaliar a Etapa 3 (sincronização incremental de progresso).

## 5. Rollback

- Remover `config/questionBankManifest`: os clientes novos voltam ao caminho
  legado automaticamente.
- Manter `config/questionBank` e os pacotes legados atualizados durante toda a
  transição.
- Não apagar pacotes antigos enquanto houver clientes com versão anterior.

## 6. Retenção e limpeza de pacotes imutáveis

Como os pacotes são content-addressados (`questionPacks/{id}_{hash}`), cada nova
versão do banco cria novos documentos e os antigos permanecem no Firestore. Sem
uma política de retenção, o armazenamento cresce ilimitadamente.

### Estratégia recomendada

O publicador deve adicionar um campo `retainUntil` (timestamp) a cada pacote
publicado, indicando até quando o documento deve ser mantido:

```json
{
  "packId": "p001",
  "hash": "<sha256>",
  "retainUntil": "<timestamp de expiração>",
  ...
}
```

### Limpeza

O Firebase Spark não inclui Cloud Functions, então a limpeza não pode ser
automatizada via funções servidoras. O publicador deve:

1. Manter apenas as versões de pacote necessárias para os clientes ativos.
2. Antes de publicar uma nova versão do banco, revisar e remover pacotes
   antigos que não são mais referenciados por nenhum manifesto em uso.
3. Não remover `config/questionBank` nem pacotes legados enquanto houver
   clientes com versão anterior que consultam por `version`.

### Exemplo de cálculo

Se o banco for atualizado mensalmente com 79 pacotes de ~850 KiB cada:

- 1 versão: ~67 MiB
- 12 versões (1 ano): ~800 MiB (próximo ao limite de 1 GiB do Spark)
- 24 versões (2 anos): ~1,6 GiB (excede o limite gratuito)

Portanto, recomenda-se reter no máximo 6 a 12 versões de pacotes antigos,
removendo versões que não são mais necessárias para clientes ativos.
