#!/usr/bin/env python3
"""Serialize individually authored items; never generate variant questions from templates."""
import json
from pathlib import Path
from collections import Counter

ROOT = Path(__file__).resolve().parents[1]
TOPICS = {
    'Segurados obrigatórios e facultativos do RGPS': 'Segurados obrigatórios e facultativos',
    'Dependentes do RGPS': 'Dependentes',
    'Qualidade de segurado': 'Qualidade de segurado e período de graça',
    'Acidente do trabalho e auxílio-acidente': 'Acidente do trabalho',
    'Cálculo e manutenção dos benefícios': 'Cálculo e reajustamento de benefícios',
    'Custeio da Seguridade Social': 'Contribuições previdenciárias',
    'Organização e princípios da Seguridade Social': 'Seguridade Social: origem, evolução e princípios',
    'LOAS e Benefício de Prestação Continuada': 'LOAS e Benefício de Prestação Continuada (BPC)',
    'Interpretação, coesão e reescrita': 'Compreensão e interpretação de textos',
    'Concordância e sintaxe': 'Concordância verbal e nominal',
    'Pontuação, regência e crase': 'Regência verbal e nominal e crase',
    'Processo administrativo federal': 'Processo administrativo federal · Lei nº 9.784/1999',
    'Direitos fundamentais e Administração Pública': 'Direitos e deveres individuais e coletivos · Art. 5º',
    'Código de Ética do Servidor Público Federal': 'Código de Ética · Decreto 1.171/1994',
    'Proposições, equivalências e argumentos': 'Estruturas lógicas e tabela-verdade',
    'Segurança, internet e ferramentas de escritório': 'Segurança da informação',
}

def build():
    items = []
    for line in (ROOT / 'editorial/autoral_210.tsv').read_text().splitlines():
        if not line.strip():
            continue
        if line.startswith('@'):
            subject, topic, origin = line[1:].split('|')
            topic = TOPICS.get(topic, topic)
            continue
        level, answer, prompt, explanation, reference = line.split('|')
        difficulty = {'F': 'Fácil', 'M': 'Médio', 'D': 'Difícil'}[level]
        if subject == 'Português':
            if any(word in reference for word in ('Pontuação', 'pontuação', 'Vocativo', 'Separação', 'relativa explicativa', 'Relativas')):
                item_topic = 'Pontuação'
            elif any(word in reference for word in ('Crase', 'crase', 'Regência', 'regência', 'Há e a')):
                item_topic = 'Regência verbal e nominal e crase'
            elif any(word in reference for word in ('Voz', 'voz', 'passiva', 'Locução', 'locuções')):
                item_topic = 'Verbos, tempos e vozes'
            elif 'Concordância' in reference or 'impessoais' in reference or 'haver' in reference or 'Sujeito' in reference:
                item_topic = 'Concordância verbal e nominal'
            elif any(word in reference for word in ('Coesão', 'Ambiguidade', 'Conectores', 'Conjunções', 'concessivas')):
                item_topic = 'Coesão e coerência'
            else:
                item_topic = topic
        elif subject == 'Direito Constitucional':
            item_topic = 'Administração Pública · Arts. 37 a 41' if reference.startswith('Art. 37') else topic
        elif subject == 'Informática':
            item_topic = ('Editores de texto e planilhas' if 'planilhas' in reference else
                          'Correio eletrônico' if 'Correio' in reference else
                          'Redes, Internet e Intranet' if 'navegação web' in reference else topic)
        elif subject == 'Raciocínio Lógico':
            item_topic = ('Lógica de argumentação e diagramas lógicos' if 'modus' in explanation.lower() or 'argumentos' in reference else
                          'Equivalências e negações lógicas' if any(x in reference for x in ('Negação', 'De Morgan', 'Contraposição', 'Recíproca')) else topic)
        else:
            item_topic = topic
        extra_ref = origin if origin.startswith('https://') else reference
        if subject == 'Informática' and 'planilhas' in reference:
            extra_ref = 'https://support.microsoft.com/pt-br/excel/switch-between-relative-absolute-and-mixed-references'
        if subject == 'Informática' and origin.startswith('https://cartilha') and 'CERT.br' in reference:
            extra_ref = 'https://cartilha.cert.br/fasciculos/'
        record = dict(id=2100001+len(items), subject=subject, discipline=subject, topic=item_topic,
                      subtopic=reference, difficulty=difficulty, prompt=prompt,
                      options=['Certo', 'Errado'], correctIndex={'C': 0, 'E': 1}[answer],
                      explanation=f'{explanation}\nFundamento: {reference}.',
                      source=f'Treino autoral INSS Aprova · {difficulty} · {item_topic}',
                      legalReference=f'{reference} · {extra_ref}' if subject.startswith('Direito') or subject == 'Ética' else None)
        items.append(record)
    assert len(items) == 300
    assert Counter(x['difficulty'] for x in items) == {'Fácil':100,'Médio':100,'Difícil':100}
    assert Counter(x['subject'] for x in items) == {'Direito Previdenciário':180, 'Português':45, 'Direito Administrativo':15, 'Direito Constitucional':15, 'Ética':15, 'Raciocínio Lógico':15, 'Informática':15}
    return items

if __name__ == '__main__':
    destination = ROOT / 'app/src/main/assets/questions_autoral_210.json'
    destination.parent.mkdir(parents=True, exist_ok=True)
    destination.write_text(json.dumps(build(), ensure_ascii=False, indent=2)+'\n')
    print('300 questões autorais serializadas; 100 por dificuldade.')
