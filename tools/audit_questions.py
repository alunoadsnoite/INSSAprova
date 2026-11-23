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


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("bank", type=Path, nargs="?", default=Path("app/src/main/assets/questions.json"))
    parser.add_argument("--report", type=Path, help="Write candidate groups with their question IDs as JSON")
    args = parser.parse_args()
    questions = json.loads(args.bank.read_text(encoding="utf-8"))
    if not isinstance(questions, list) or not questions:
        parser.error("O banco deve conter uma lista com pelo menos uma questão.")
    ids = Counter()
    prompts = defaultdict(list)
    templates = defaultdict(list)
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
        if len(explanation.split()) >= 8:
            templates[subject, normalized_options, correct, explanation].append(identifier)

    errors.extend(f"ID duplicado: {identifier}" for identifier, count in ids.items() if count > 1)
    exact = [[identifier for identifier, _ in group] for group in prompts.values() if len(group) > 1]
    conflicting = [group for group in prompts.values() if len({answer for _, answer in group}) > 1]
    same_explanation = [group for group in templates.values() if len(group) > 1]

    report = {
        "question_count": len(questions),
        "errors": errors,
        "normalized_prompt_groups": exact,
        "conflicting_answer_groups": conflicting,
        "shared_explanation_groups": same_explanation,
    }
    print(f"{len(questions)} questões, {len(errors)} erros estruturais")
    print(f"{len(exact)} grupos com enunciado e opções equivalentes")
    print(f"{len(conflicting)} grupos com divergência de gabarito")
    print(f"{len(same_explanation)} grupos com opções, gabarito e explicação em comum")
    if args.report:
        args.report.write_text(json.dumps(report, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    for error in errors:
        print(error)
    return bool(errors)


if __name__ == "__main__":
    raise SystemExit(main())
