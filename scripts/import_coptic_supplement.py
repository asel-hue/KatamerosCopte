"""Complète la Bible copte de katameros-api avec les passages qui y manquent.

    python -I -X utf8 scripts/import_coptic_supplement.py

Source : Coptic SCRIPTORIUM (CC-BY 4.0, texte de Marcion et Hany Takla), figée sur COMMIT.
Pour 2 Jean, 3 Jean et Jude, le texte est comparé lettre à lettre à l'édition d'eBible.org (Horner,
domaine public) ; seules les espaces peuvent différer. Aucun mot n'est corrigé ni complété.
eBible.org refuse parfois les téléchargements automatiques : enregistrer alors copbhc_usfm.zip à la main
dans .import/coptic-scriptorium/.
Écrit scripts/data/coptic_supplement.json, dans la numérotation du lectionnaire, lu par import_katameros.py.
"""
from __future__ import annotations

import html
import io
import json
import re
import unicodedata
import urllib.request
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
CACHE = ROOT / ".import" / "coptic-scriptorium"
OUTPUT = ROOT / "scripts" / "data" / "coptic_supplement.json"
COMMIT = "6fb51458e7156dd5387c2b2dca207aac1692e4d0"
SCRIPTORIUM = f"https://raw.githubusercontent.com/CopticScriptorium/corpora/{COMMIT}"
EBIBLE = "https://ebible.org/Scriptures/copbhc_usfm.zip"

# Mots liés au suivant dans le corpus, écrits séparément dans la Bible de l'application.
SEPARATE = set("ϧⲉⲛ ⲛⲉⲙ ⲉⲑⲃⲉ ϩⲓⲧⲉⲛ ϩⲓϫⲉⲛ ⲉϫⲉⲛ ϫⲉ ⲛⲧⲉ ⲕⲁⲧⲁ ϣⲁ ϩⲁ ϩⲓ ⲟⲩⲃⲉ ⲓⲥϫⲉⲛ ⲟⲩⲧⲉ ⲛⲧⲉⲛ ϩⲱⲥ ⲡⲁⲣⲁ ⲟⲩⲟϩ".split())

# Psaume 115 de la Septante = 116:10-19 : verset du corpus -> (verset du lectionnaire, début du texte).
PSALM_116 = {
    "1": [(10, ""), (11, "ⲁ̀ⲛⲟⲕ ⲁⲓϫⲟⲥ"), (12, "ⲟⲩⲡⲉ ϯⲛⲁⲧⲏⲓϥ")],
    "2": [(13, ""), (14, "ϯⲛⲁϯ")],
    "3": [(15, ""), (16, "ⲱ ⲡϭⲟⲓⲥ"), (17, "ϯⲛⲁϣⲱⲧ")],
    "4": [(17, ""), (18, "ϯⲛⲁϯ"), (19, "ϧⲉⲛ ⲛⲓⲁⲩⲗⲏⲟⲩ")],
}


def fetch(url: str, name: str) -> bytes:
    path = CACHE / name
    if not path.exists():
        with urllib.request.urlopen(url, timeout=60) as response:
            data = response.read()
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_bytes(data)
    return path.read_bytes()


def plain(text: str) -> str:
    return "".join(c for c in text if not unicodedata.combining(c))


def scriptorium(corpus: str, name: str) -> dict[str, str]:
    """Versets d'un chapitre. Certains fichiers TEI sont mal formés : lecture par motifs."""
    url = f"{SCRIPTORIUM}/bohairic.{corpus}/bohairic.{corpus}_TEI/{name}.xml"
    body = fetch(url, f"{COMMIT[:8]}-{name}.xml").decode("utf-8").split("<body>")[1]
    verses: dict[str, str] = {}
    for number, content in re.findall(r'<p n="([^"]*)">(.*?)(?=<p n="|</body>)', body, re.S):
        words: list[str] = []
        for phrase in content.split("<phr>")[1:]:
            word = ""
            for kind, token in re.findall(r'<w type="([^"]*)"[^>]*>(.*?)</w>', phrase, re.S):
                token = "".join(html.unescape(re.sub("<[^>]*>", "", token)).split())
                bare = plain(token)
                if bare == "ϧⲉⲛ" and word:
                    words.append(word)
                    word = ""
                word += token
                if (kind in ("PREP", "CONJ") and bare in SEPARATE) or bare == "ⲛϫⲉ":
                    words.append(word)
                    word = ""
            if word:
                words.append(word)
        text = re.sub(r"\s+([.:,;])", r"\1", " ".join(words))
        text = re.sub(r"(?<!\S)((?:ⲛ̀?|ⲙ̀?)?(?:ⲫⲏ|ⲑⲏ|ⲛⲏ))(?=ⲉ[ⲧⲑ])", r"\1 ", text)
        text = re.sub(r"(?<!\S)(ⲉ̀?ⲃⲟⲗ|ϧⲁⲧⲉⲛ)(?=[ⲟϩⲛ])", r"\1 ", text)
        verses[number] = f"{verses.get(number, '')} {text}".strip()
    return verses


def ebible(code: str) -> dict[str, str]:
    with zipfile.ZipFile(io.BytesIO(fetch(EBIBLE, "copbhc_usfm.zip"))) as archive:
        name = next(n for n in archive.namelist() if f"-{code}copbhc" in n)
        text = archive.read(name).decode("utf-8-sig")
    return {n: " ".join(v.lower().split()) for n, v in re.findall(r"\\v (\d+) ([^\\]*)", text)}


def letters(text: str) -> str:
    return "".join(text.split()).rstrip(".")


def merge_spaces(first: str, second: str) -> str:
    """Même suite de lettres : garde les espaces de l'une ou de l'autre édition."""
    if letters(first) != letters(second):
        raise ValueError(f"éditions divergentes :\n  {first}\n  {second}")

    def breaks(text: str) -> set[int]:
        found, position = set(), 0
        for word in text.split():
            position += len(word)
            found.add(position)
        return found

    cuts = breaks(first) | breaks(second)
    text = "".join(c + (" " if i in cuts else "") for i, c in enumerate("".join(first.split()), 1)).strip()
    # Prépositions coupées par l'une des deux éditions seulement.
    return text.replace(" ϩⲓ ⲧⲉⲛ ", " ϩⲓⲧⲉⲛ ").replace(" ⲛⲧⲉ ⲛ ", " ⲛⲧⲉⲛ ")


def psalm_116() -> dict[int, str]:
    result: dict[int, str] = {}
    source = scriptorium("ot", "19_Psalmi_115")
    for number, parts in PSALM_116.items():
        text = source[number]
        starts = [text.index(start) for _, start in parts] + [len(text)]
        for (verse, _), begin, end in zip(parts, starts, starts[1:]):
            result[verse] = f"{result.get(verse, '')} {text[begin:end].strip()}".strip()
    return result


def main() -> None:
    chapters: dict[str, dict[int, str]] = {"19:116": psalm_116()}
    for chapter, last in ((12, 25), (24, 25), (29, 25)):  # dernier verset manquant de Job
        chapters[f"18:{chapter}"] = {last: scriptorium("ot", f"18_Iob_{chapter}")[str(last)]}
    # Daniel : le corpus numérote autrement (Suzanne, Bel et le dragon et les visions à part).
    for chapter, name in ((6, "27_Daniel_08"), (7, "27_Daniel_09")):
        chapters[f"27:{chapter}"] = {int(n): t for n, t in scriptorium("ot", name).items()}
    bel = {1: scriptorium("ot", "27_Daniel_16")["65"]}
    bel |= {int(n) + 1: t for n, t in scriptorium("ot", "27_Daniel_17").items()}
    bel |= {int(n) + 22: t for n, t in scriptorium("ot", "27_Daniel_18").items()}
    chapters["27:14"] = bel
    for book, name, code in ((63, "24_II_John_01", "2JN"), (64, "25_III_John_01", "3JN"), (65, "26_Jude_01", "JUD")):
        other = ebible(code)
        chapters[f"{book}:1"] = {int(n): merge_spaces(t, other[n]) for n, t in scriptorium("nt", name).items()}
    third_john = chapters["64:1"]
    third_john[14] += " " + third_john.pop(15)  # un seul verset 14 dans le lectionnaire

    for key, verses in chapters.items():
        if any(not text or "[" in text for text in verses.values()):
            raise ValueError(f"{key} : verset vide ou lacunaire dans la source")
    OUTPUT.write_text(
        json.dumps({
            "source": "Coptic SCRIPTORIUM, CC-BY 4.0 (Marcion, Hany Takla)",
            "commit": COMMIT,
            "chapters": {k: {str(n): t for n, t in sorted(v.items())} for k, v in chapters.items()},
        }, ensure_ascii=False, indent=1) + "\n",
        encoding="utf-8", newline="\n",
    )
    print(f"{OUTPUT.name} : {sum(map(len, chapters.values()))} versets, {len(chapters)} chapitres")


if __name__ == "__main__":
    main()
