#!/usr/bin/env python3
"""Validate the bundled bank and list candidates for editorial review."""

import argparse
from collections import Counter, defaultdict
import json
from pathlib import Path
import re
import unicodedata


def normalize(text):
    text = unicodedata.normalize("NFKC", text.casefold())
    return " ".join(re.findall(r"\w+|[^\s]", text))


BASIC_DISCIPLINES = {
    "Português", "Direito Constitucional", "Ética",
    "Direito Administrativo", "Informática", "Raciocínio Lógico",
}

BOILERPLATE = re.compile(
    r"^(?:assinale a alternativa correta \.|para revisar o conteúdo , responda :|"
    r"em uma questão objetiva , identifique a resposta correta :)\s+"
)


def discipline_for(subject):
    if subject == "Ética no Serviço Público":
        return "Ética"
    return subject if subject in BASIC_DISCIPLINES else "Direito Previdenciário"


def editorial_prompt(prompt):
    return BOILERPLATE.sub("", prompt)



def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("bank", type=Path, nargs="?", default=Path("app/src/main/assets/questions.json"))
    parser.add_argument("--report", type=Path, help="Write candidate groups with their question IDs as JSON")
    parser.add_argument("--topic-catalog", type=Path, help="Taxonomia de matérias e assuntos para conferir também os assuntos vazios")
    parser.add_argument("--min-per-topic", type=int, help="Mínimo de enunciados distintos por assunto")
    args = parser.parse_args()
    if args.min_per_topic is not None and args.min_per_topic < 1:
        parser.error("--min-per-topic deve ser maior que zero.")
    catalog = set()
    if args.topic_catalog:
        data = json.loads(args.topic_catalog.read_text(encoding="utf-8"))
        catalog = {(discipline, topic) for discipline, topics in data.items() for topic in topics}
    questions = json.loads(args.bank.read_text(encoding="utf-8"))
    if not isinstance(questions, list) or not questions:
        parser.error("O banco deve conter uma lista com pelo menos uma questão.")
    ids = Counter()
    prompts = defaultdict(list)
    templates = defaultdict(list)
    editorial_groups = defaultdict(list)
    normalized_groups = defaultdict(list)
    topic_totals = Counter()
    topic_distinct = defaultdict(set)
    errors = []
    for position, question in enumerate(questions, start=1):
        if not isinstance(question, dict):
            errors.append(f"Registro {position}: esperava um objeto")
            continue
        identifier = question.get("id")
        if type(identifier) is not int or identifier < 1:
            errors.append(f"Registro {position}: ID inválido")
            continue
        ids[identifier] += 1
        options = question.get("options")
        correct = question.get("correctIndex")
        texts = [question.get(field) for field in ("subject", "prompt", "explanation")]
        if (not all(isinstance(text, str) and text.strip() for text in texts)
            or not isinstance(options, list) or len(options) < 2
            or not all(isinstance(option, str) and option.strip() for option in options)
            or type(correct) is not int or not 0 <= correct < len(options)):
            errors.append(f"Questão {identifier}: campos obrigatórios ou gabarito inválidos")
            continue
        subject, prompt, explanation = map(normalize, texts)
        normalized_options = tuple(map(normalize, options))
        prompts[subject, prompt, normalized_options].append((identifier, correct))
        option_set = tuple(sorted(normalized_options))
        normalized_groups[prompt, option_set].append(identifier)
        fingerprint = (editorial_prompt(prompt), option_set)
        editorial_groups[fingerprint].append((identifier, normalized_options[correct]))

        if args.topic_catalog or args.min_per_topic is not None:
            topic = question.get("topic")
            if not isinstance(topic, str) or not topic.strip() or re.match(
                r"^(?:outros?|outras?|diversos?|diversas?|sem assunto|questões gerais)\b", normalize(topic)
            ):
                errors.append(f"Questão {identifier}: assunto vazio ou genérico")
            else:
                topic_key = (discipline_for(question["subject"]), topic.strip())
                topic_totals[topic_key] += 1
                topic_distinct[topic_key].add(fingerprint)
                if args.topic_catalog and topic_key not in catalog:
                    errors.append(f"Questão {identifier}: assunto fora do catálogo: {topic_key}")
        if len(explanation.split()) >= 8:
            templates[subject, normalized_options, correct, explanation].append(identifier)

    errors.extend(f"ID duplicado: {identifier}" for identifier, count in ids.items() if count > 1)
    exact = [[identifier for identifier, _ in group] for group in prompts.values() if len(group) > 1]
    conflicting = [group for group in prompts.values() if len({answer for _, answer in group}) > 1]
    same_explanation = [group for group in templates.values() if len(group) > 1]

    exact_across_disciplines = [group for group in normalized_groups.values() if len(group) > 1]
    editorial_duplicates = [[qid for qid, _ in group] for group in editorial_groups.values() if len(group) > 1]
    editorial_conflicts = [group for group in editorial_groups.values() if len({value for _, value in group}) > 1]
    coverage = [
        {"discipline": discipline, "topic": topic, "total": topic_totals[discipline, topic],
         "distinct": len(topic_distinct[discipline, topic])}
        for discipline, topic in sorted(catalog | set(topic_totals))
    ]
    if args.min_per_topic is not None:
        for row in coverage:
            if row["distinct"] < args.min_per_topic:
                errors.append(
                    f'{row["discipline"]} · {row["topic"]}: {row["distinct"]} enunciados distintos, mínimo {args.min_per_topic}'
                )

    report = {
        "question_count": len(questions),
        "errors": errors,
        "normalized_prompt_groups": exact,
        "conflicting_answer_groups": conflicting,
        "shared_explanation_groups": same_explanation,
        "exact_groups_across_disciplines": exact_across_disciplines,
        "editorial_duplicate_groups": editorial_duplicates,
        "editorial_conflicting_answer_groups": editorial_conflicts,
        "topic_coverage": coverage,
    }
    print(f"{len(questions)} questões, {len(errors)} erros estruturais")
    print(f"{len(exact)} grupos com enunciado e opções equivalentes")
    print(f"{len(conflicting)} grupos com divergência de gabarito")
    print(f"{len(same_explanation)} grupos com opções, gabarito e explicação em comum")
    print(f"{len(exact_across_disciplines)} grupos exatos considerando todas as matérias e a ordem livre das alternativas")
    print(f"{len(editorial_duplicates)} grupos após remover chamadas editoriais conhecidas")
    print(f"{len(editorial_conflicts)} grupos com gabarito divergente após normalização editorial")
    if coverage:
        print(f"{len(coverage)} assuntos, mínimo de {min(row['distinct'] for row in coverage)} enunciados distintos")
    if args.report:
        args.report.write_text(json.dumps(report, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    for error in errors:
        print(error)
    return bool(errors)


if __name__ == "__main__":
    raise SystemExit(main())
