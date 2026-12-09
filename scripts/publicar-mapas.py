#!/usr/bin/env python3
"""Publica os mapas mentais na coleção mindMaps do Firestore.

Uso (no Cloud Shell do projeto inssaprovaweb, dono logado, a partir da
raiz do repositório INSSAprova):

    python3 scripts/publicar-mapas.py --dry-run   # só valida, não grava
    python3 scripts/publicar-mapas.py             # grava e verifica

Lê app/src/main/assets/maps/*.webp e grava um documento por mapa em
mindMaps/<nome-sem-extensão> com os campos:
  file  - nome completo do arquivo (ex.: previdenciario-67-1.webp)
  data  - WebP em base64
  bytes - tamanho original do arquivo
  hash  - sha256 hex do arquivo

O app baixa cada mapa sob demanda (cache em filesDir/maps), então os
WebP não precisam mais ir dentro do APK. Nada é gravado se qualquer
validação inicial falhar (arquivo vazio, nome inválido ou documento
acima do limite de 1 MiB do Firestore).

Antes de rodar pela primeira vez, publique a regra do Firestore para a
coleção mindMaps (trecho em docs/mapas-sob-demanda.md): leitura só para
admin/pago, escrita só admin. Este script usa as credenciais do dono
no Cloud Shell (gcloud), que ignoram as regras de segurança.
"""
import argparse
import base64
import hashlib
import json
import os
import re
import subprocess
import sys
import urllib.request

BASE = "https://firestore.googleapis.com/v1/projects/inssaprovaweb/databases/(default)/documents"
DOC_LIMIT = 1024 * 1024  # 1 MiB por documento no Firestore
BATCH_DOCS = 5           # ~2 MB por requisição; 266 mapas em ~54 chamadas
NAME_RE = re.compile(r"^[A-Za-z0-9][A-Za-z0-9._-]*\.webp$")


def token():
    return subprocess.check_output(
        ["gcloud", "auth", "print-access-token"], text=True).strip()


TOKEN = None


def req(path, method="GET", body=None):
    r = urllib.request.Request(
        BASE + path, method=method,
        data=json.dumps(body).encode() if body is not None else None,
        headers={"Authorization": "Bearer " + TOKEN,
                 "Content-Type": "application/json"})
    with urllib.request.urlopen(r) as resp:
        return json.load(resp)


def load_maps(maps_dir):
    files = sorted(f for f in os.listdir(maps_dir) if f.endswith(".webp"))
    assert files, f"nenhum .webp em {maps_dir}"
    docs = []
    for name in files:
        assert NAME_RE.match(name) and ".." not in name, f"nome inválido: {name}"
        raw = open(os.path.join(maps_dir, name), "rb").read()
        assert raw, f"arquivo vazio: {name}"
        data = base64.b64encode(raw).decode()
        # Estimativa conservadora do tamanho do documento gravado.
        doc_bytes = len(data) + len(name) + 200
        assert doc_bytes < DOC_LIMIT, (
            f"{name}: documento de ~{doc_bytes} bytes passa do limite de 1 MiB")
        docs.append({
            "id": name[:-len(".webp")],
            "file": name,
            "data": data,
            "bytes": len(raw),
            "hash": hashlib.sha256(raw).hexdigest(),
        })
    ids = [d["id"] for d in docs]
    assert len(set(ids)) == len(ids), "IDs de mapa duplicados"
    return docs


def write_docs(docs):
    for start in range(0, len(docs), BATCH_DOCS):
        chunk = docs[start:start + BATCH_DOCS]
        writes = [{
            "update": {
                "name": "projects/inssaprovaweb/databases/(default)/documents/"
                        f"mindMaps/{d['id']}",
                "fields": {
                    "file": {"stringValue": d["file"]},
                    "data": {"stringValue": d["data"]},
                    "bytes": {"integerValue": str(d["bytes"])},
                    "hash": {"stringValue": d["hash"]},
                },
            }
        } for d in chunk]
        req(":batchWrite", "POST", {"writes": writes})
        print(f"gravados {min(start + BATCH_DOCS, len(docs))}/{len(docs)}")


def verify(docs):
    """Relê file/hash/bytes de todos os documentos (sem baixar o base64)."""
    body = {"structuredQuery": {
        "from": [{"collectionId": "mindMaps"}],
        "select": {"fields": [{"fieldPath": f} for f in ("file", "bytes", "hash")]},
        "limit": 1000}}
    rows = req(":runQuery", "POST", body)
    remote = {}
    for row in rows:
        doc = row.get("document")
        if not doc:
            continue
        fields = doc["fields"]
        remote[doc["name"].rsplit("/", 1)[-1]] = (
            fields["file"]["stringValue"],
            int(fields["bytes"]["integerValue"]),
            fields["hash"]["stringValue"],
        )
    expected = {d["id"]: (d["file"], d["bytes"], d["hash"]) for d in docs}
    assert remote == expected, (
        f"verificação falhou: {len(remote)} documentos no servidor, "
        f"{len(expected)} esperados; "
        f"faltando={sorted(set(expected) - set(remote))[:5]} "
        f"divergentes={[k for k in expected if k in remote and remote[k] != expected[k]][:5]}")
    print(f"verificação ok: {len(remote)} documentos, hashes conferem")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--maps-dir", default="app/src/main/assets/maps")
    parser.add_argument("--dry-run", action="store_true",
                        help="valida os arquivos sem gravar nada")
    args = parser.parse_args()

    docs = load_maps(args.maps_dir)
    total = sum(d["bytes"] for d in docs)
    print(f"{len(docs)} mapas, {total / 1e6:.1f} MB no total, "
          f"maior documento ~{max(len(d['data']) for d in docs) / 1024:.0f} KB base64")
    if args.dry_run:
        print("dry-run: nada gravado")
        return

    global TOKEN
    TOKEN = token()
    write_docs(docs)
    verify(docs)
    print("mapas publicados em mindMaps")


if __name__ == "__main__":
    sys.exit(main())
