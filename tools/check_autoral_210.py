#!/usr/bin/env python3
"""Check metadata, reproducibility, and collisions with the existing bank."""
import json
from collections import Counter
from pathlib import Path
from build_autoral_210 import ROOT, build
from audit_questions import normalize, editorial_prompt

new = json.loads((ROOT/'app/src/main/assets/questions_autoral_210.json').read_text())
assert new == build(), 'O JSON difere dos originais editoriais'
assert len({q['id'] for q in new}) == 300
assert all(q['difficulty'] in ('Fácil','Médio','Difícil') for q in new)
assert all(q['source'].startswith('Treino autoral INSS Aprova · ') for q in new)
assert all(q['legalReference'] for q in new if q['subject'].startswith('Direito') or q['subject'] == 'Ética')
assert Counter(q['difficulty'] for q in new) == {'Fácil':100,'Médio':100,'Difícil':100}

def fingerprint(q):
    return (editorial_prompt(normalize(q['prompt'])), tuple(sorted(map(normalize, q['options']))))

assert len({fingerprint(q) for q in new}) == 300
original_path=ROOT/'app/src/main/assets/questions.json'
if original_path.exists():
    original=json.loads(original_path.read_text())
    assert not ({q['id'] for q in new} & {q['id'] for q in original}), 'IDs colidem com o banco anterior'
    matches={fingerprint(q):q['id'] for q in original}
    duplicated=[(q['id'],matches[fingerprint(q)]) for q in new if fingerprint(q) in matches]
    assert not duplicated, f'Novos enunciados duplicam questões existentes: {duplicated}'
    print(f'Banco anterior: {len(original)}; novo lote: 300; sem colisões de ID ou enunciado.')
else:
    print('Lote validado localmente; comparação com banco original será executada no CI.')
