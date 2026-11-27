from pathlib import Path
import requests

DEST = Path("scripts/legislation/sources")
DEST.mkdir(parents=True, exist_ok=True)

BASE = "https://www.planalto.gov.br/ccivil_03"

LAWS = {
    "cf1988": f"{BASE}/constituicao/constituicao.htm",
    "lei8212": f"{BASE}/leis/l8212cons.htm",
    "lei8213": f"{BASE}/leis/l8213cons.htm",
    "decreto3048": f"{BASE}/decreto/d3048.htm",
    "ec103": f"{BASE}/constituicao/emendas/emc/emc103.htm",
    "lei8742": f"{BASE}/leis/l8742.htm",
    "decreto6214": f"{BASE}/_ato2007-2010/2007/decreto/d6214.htm",
    "lei8112": f"{BASE}/leis/l8112cons.htm",
    "lei9784": f"{BASE}/leis/l9784.htm",
    "decreto1171": f"{BASE}/decreto/d1171.htm",
    "lei13146": f"{BASE}/_ato2015-2018/2015/lei/l13146.htm",
}

for name, url in LAWS.items():
    try:
        response = requests.get(
            url,
            timeout=60,
            headers={"User-Agent": "Mozilla/5.0"}
        )
        response.raise_for_status()

        path = DEST / f"{name}.html"
        path.write_bytes(response.content)

        print(f"[OK] {name}: {path.stat().st_size} bytes")

    except requests.RequestException as error:
        print(f"[ERRO] {name}: {error}")

print("Download finalizado.")
