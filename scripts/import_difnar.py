"""Importe le Difnar (antiphonaire) depuis le dépôt asel-hue/difnar-francais vers les JSON embarqués.

Usage :
    python -I -X utf8 scripts/import_difnar.py                  # clone ou met à jour .import/difnar-francais
    python -I -X utf8 scripts/import_difnar.py --source DOSSIER  # dossier contenant source/difnar-*.md

Sortie : app/src/main/assets/katameros/difnar/MM.json (un fichier par mois copte, 13 mois), de la forme
    {"month": 1, "days": [{"day": 1, "title": {"fr": "...", "ar": "..."},
      "hymns": [{"mode": "adam", "label": {"fr": "...", "ar": "..."}, "cop": "...", "ar": "...", "fr": "..."}]}]}

Texte : une ligne par paragraphe (séparées par "\\n") ; italique Markdown converti en <i>…</i> ;
notes de bas de page (^[…], notes du traducteur et choix de traduction) retirées.
Après l'import, lancer scripts/validate_content.py --write pour mettre à jour le manifest.
"""
from __future__ import annotations

import argparse
import html
import json
import re
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
OUT = ROOT / "app" / "src" / "main" / "assets" / "katameros" / "difnar"
REPO = "https://github.com/asel-hue/difnar-francais.git"
CACHE = ROOT / ".import" / "difnar-francais"

MODES = {
    "adam": {"fr": "Tropaire sur le mode Adam", "ar": "الطرح الآدام"},
    "watos": {"fr": "Tropaire sur le mode Watos", "ar": "الطرح الواطس"},
}
AR_TITLE_PREFIX = re.compile(r"^دفنار\s+اليوم\s+.*?\s+المبارك\s*")


def fetch() -> Path:
    """Clone (ou met à jour) le dépôt du Difnar dans .import/ ; l'authentification passe par git / gh."""
    if (CACHE / ".git").is_dir():
        subprocess.run(["git", "-C", str(CACHE), "pull", "--ff-only", "--quiet"], check=True)
    else:
        CACHE.parent.mkdir(parents=True, exist_ok=True)
        subprocess.run(["git", "clone", "--depth", "1", "--quiet", REPO, str(CACHE)], check=True)
    sha = subprocess.run(["git", "-C", str(CACHE), "rev-parse", "--short", "HEAD"], capture_output=True, text=True)
    print(f"difnar-francais @ {sha.stdout.strip()}")
    return CACHE


def strip_footnotes(text: str) -> str:
    """Retire les ^[…] (avec crochets imbriqués éventuels)."""
    out, i = [], 0
    while i < len(text):
        if text.startswith("^[", i):
            depth, j = 1, i + 2
            while j < len(text) and depth:
                depth += {"[": 1, "]": -1}.get(text[j], 0)
                j += 1
            i = j
            continue
        out.append(text[i])
        i += 1
    return "".join(out)


def inline(line: str) -> str:
    line = strip_footnotes(line).strip()
    line = html.escape(line, quote=False)
    line = re.sub(r"\*\*(.+?)\*\*", r"<b>\1</b>", line)
    line = re.sub(r"(?<![\w*])\*(?!\s)(.+?)(?<!\s)\*(?![\w*])", r"<i>\1</i>", line)
    return re.sub(r"\s{2,}", " ", line)


def parse_month(path: Path) -> dict:
    lines = path.read_text(encoding="utf-8").splitlines()
    month = int(re.search(r"^numero:\s*(\d+)", "\n".join(lines[:6]), re.M).group(1))
    days: list[dict] = []
    day = hymn = None
    block: str | None = None
    buf: list[str] = []

    def close_block():
        nonlocal buf
        text = "\n".join(l for l in (inline(x) for x in buf) if l)
        buf = []
        if day is None or not text:
            return
        if hymn is None:
            if block == "ar":
                # Titre arabe : sans la formule « دفنار اليوم … المبارك » qui répète la date.
                flat = " ".join(text.split("\n"))
                day["title"]["ar"] = AR_TITLE_PREFIX.sub("", flat).strip() or flat
            return
        key = "cop" if block == "copte" else block
        hymn[key] = (hymn[key] + "\n" + text) if key in hymn else text

    for raw in lines:
        line = raw.rstrip()
        if block is not None:
            if line == ":::":
                close_block()
                block = None
            else:
                buf.append(line)
            continue
        if line.startswith("::: "):
            block = line[4:].strip()
            continue
        if line.startswith("## "):
            m = re.match(r"##\s+(\d+)\s+\S+\s+[–-]\s+(.*)", line)
            title = inline(m.group(2))
            day = {"day": int(m.group(1)), "title": {"fr": html.unescape(title)}, "hymns": []}
            days.append(day)
            hymn = None
            continue
        if line.startswith("<!-- sommaire:") and day is not None:
            day["title"]["fr"] = strip_footnotes(line[len("<!-- sommaire:"):].removesuffix("-->")).strip()
            continue
        if line.startswith("### ") and day is not None:
            label = strip_footnotes(line[4:]).strip().strip("[]").replace("]", "").strip()
            mode = "watos" if "watos" in label.lower() else "adam"
            extra = label.split(",", 1)[1].strip() if "," in label else ""
            hymn = {"mode": mode, "label": {"fr": label, "ar": MODES[mode]["ar"]}}
            if not extra:
                hymn["label"]["fr"] = MODES[mode]["fr"]
            day["hymns"].append(hymn)
    return {"month": month, "days": days}


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--source", type=Path, help="dossier du Difnar (contenant source/difnar-*.md)")
    args = parser.parse_args()
    base = args.source or fetch()
    files = sorted((base / "source").glob("difnar-*.md"))
    if len(files) != 13:
        print(f"13 fichiers attendus dans {base / 'source'}, {len(files)} trouvés", file=sys.stderr)
        return 1
    OUT.mkdir(parents=True, exist_ok=True)
    total = 0
    for f in files:
        data = parse_month(f)
        for d in data["days"]:
            if not d["hymns"] or any("fr" not in h or "ar" not in h for h in d["hymns"]):
                print(f"  attention : {f.name} jour {d['day']} incomplet", file=sys.stderr)
        total += len(data["days"])
        target = OUT / f"{data['month']:02d}.json"
        with target.open("w", encoding="utf-8", newline="\n") as out:
            json.dump(data, out, ensure_ascii=False, indent=1)
            out.write("\n")
    print(f"{total} jours écrits dans {OUT.relative_to(ROOT)}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
