import json
import argparse
import re
from pathlib import Path
from datetime import date
from bs4 import BeautifulSoup

parser = argparse.ArgumentParser()
parser.add_argument("--id", required=True)
parser.add_argument("--title", required=True)
parser.add_argument("--description", required=True)
parser.add_argument("--url", required=True)
args = parser.parse_args()

source = Path(f"tools/legislation/sources/{args.id}.html")
output = Path(f"tools/legislation/{args.id}.preview.json")

soup = BeautifulSoup(source.read_bytes(), "lxml")

pattern = re.compile(
    r"^Art\.?\s*(\d+)[º°.]?\s*(?:-\s*([A-Z])\b)?",
    re.I
)

for tag in soup.find_all(["strike", "del", "s"]):
    tag.replace_with("[Texto tachado na fonte: " +
                     tag.get_text(" ", strip=True) + "]")

articles = []
current = None
chapter = ""
seen = set()

for p in soup.find_all(["p", "table"]):
    if p.name == "p" and p.find_parent("table"):
        continue

    if p.name == "table":
        if current is not None:
            rows = []
            for row in p.find_all("tr"):
                cells = [
                    " ".join(c.get_text(" ", strip=True).split())
                    for c in row.find_all(["td", "th"])
                ]
                rows.append(" | ".join(cells))

            current["text"] += (
                "\n\n[Tabela reproduzida da fonte oficial. "
                "Consulte a legislação vigente antes de utilizar os valores.]"
                + "\n" + "\n".join(rows)
            )
        continue
    text = " ".join(p.get_text(" ", strip=True).split())

    if re.match(r"^Brasília,\s+em\s+", text, re.I):
        break

    if not text:
        continue

    if re.match(r"^(TÍTULO|CAPÍTULO|SEÇÃO|SUBSEÇÃO)\s", text, re.I):
        chapter = text
        continue

    match = pattern.match(text)

    if match:
        number = match.group(1)
        suffix = match.group(2)
        identifier = number + ("-" + suffix.upper() if suffix else "")

        if identifier in seen:
            remainder = text[match.end():].strip(" .")

            if remainder.casefold().startswith("(vide ") and remainder.endswith(")"):
                existing = next(
                    a for a in articles
                    if a["id"] == f"art-{identifier.lower()}"
                )
                existing["text"] += "\n\n[Referência editorial] " + remainder
                print(f"Referência editorial incorporada: {identifier}")
                continue

            raise ValueError(f"Artigo duplicado: {identifier}")

        seen.add(identifier)

        current = {
            "id": f"art-{identifier.lower()}",
            "number": f"Art. {identifier}",
            "text": text,
            "chapter": chapter
        }

        articles.append(current)

    elif current is not None:
        current["text"] += "\n\n" + text

if not articles:
    raise ValueError("Nenhum artigo encontrado")

document = {
    "id": args.id,
    "title": args.title,
    "description": args.description,
    "sourceUrl": args.url,
    "updatedAt": "Consulta em " + date.today().strftime("%d/%m/%Y"),
    "articles": articles
}

output.write_text(
    json.dumps(document, ensure_ascii=False, indent=2),
    encoding="utf-8"
)

print("Artigos extraídos:", len(articles))
print("Arquivo:", output)
print("Tamanho:", output.stat().st_size, "bytes")

for article in articles[:3] + articles[-2:]:
    print("\n" + article["number"])
    print(article["text"][:500])
