# Mapas mentais sob demanda

Os 266 WebP de `app/src/main/assets/maps/` somam ~76,8 MB e não vão mais
dentro do APK (`ignoreAssetsPattern` com `*.webp` em `app/build.gradle.kts`;
o `maps/index.json` continua no APK). Na primeira abertura de cada mapa, o
app baixa o documento `mindMaps/<nome-sem-extensão>` do Firestore, valida
tamanho e hash sha256, grava em `filesDir/maps/<arquivo>` (arquivo
temporário + rename) e decodifica do cache nas aberturas seguintes. Se o
asset ainda existir no APK (build antigo), ele é usado como fallback.

## Documento no Firestore

Coleção `mindMaps`, um documento por mapa:

| Campo   | Tipo   | Conteúdo                              |
|---------|--------|---------------------------------------|
| `file`  | string | nome completo, ex. `previdenciario-67-1.webp` |
| `data`  | string | WebP em base64                        |
| `bytes` | int    | tamanho original do arquivo           |
| `hash`  | string | sha256 hex do arquivo                 |

O maior mapa tem ~415 KB (~553 KB em base64), abaixo do limite de 1 MiB
por documento.

## Regra do Firestore (publicar antes de liberar o app)

Mesmo padrão de `questionPacks`: leitura para admin/pago, escrita só
admin. Adicionar dentro do `match /databases/{database}/documents`:

```
match /mindMaps/{mapId} {
  allow get: if admin() || paid();
  allow list: if false;
  allow create, update: if admin()
    && request.resource.data.keys().hasOnly(['file', 'data', 'bytes', 'hash'])
    && request.resource.data.file is string
    && request.resource.data.data is string
    && request.resource.data.bytes is int
    && request.resource.data.bytes > 0
    && request.resource.data.bytes < 1048576
    && request.resource.data.hash is string
    && request.resource.data.hash.matches('^[0-9a-f]{64}$');
  allow delete: if admin();
}
```

## Publicação dos documentos

No Cloud Shell do projeto `inssaprovaweb` (dono logado), a partir da raiz
do repositório:

```
python3 scripts/publicar-mapas.py --dry-run
python3 scripts/publicar-mapas.py
```

O script valida todos os arquivos antes de gravar, grava em lotes e
verifica relendo `file`/`bytes`/`hash` de todos os documentos.

## Custos e riscos

- Cada mapa baixado é 1 leitura de documento no Firestore (só na primeira
  abertura; depois vem do cache local). Baixar os 266 mapas = 266 leituras
  e ~102 MB de tráfego base64 por aparelho, no pior caso.
- O cache pode ocupar até ~76,8 MB no aparelho de quem abrir todos os
  mapas. Limpar os dados do app apaga o cache.
- Primeira abertura de um mapa sem internet (e sem cache) mostra erro com
  botão "Tentar novamente"; mapas já baixados abrem offline.
