"""Ramène la Bible copte à la numérotation du lectionnaire (celle des Bibles modernes).

La Bible copte de la base suit la Septante : le « Psaume 23 » du lectionnaire y porte le numéro 22, etc.
Sans cette conversion, l'application affichait un autre psaume, ou rien. Les correspondances ont été
établies en comparant les textes verset par verset ; elles ne modifient aucun mot du texte copte.
"""
from __future__ import annotations

import re

SAMUEL_1, JOB, PSALMS, JONAH, THESSALONIANS_1 = 9, 18, 19, 32, 52

Verses = dict[tuple[int, int, int], str]

# Repères de l'autre numérotation, dans le texte : « (8) », « (113:12) ».
MARKER = re.compile(r"\((?:\d+:)?\d+\)")


def clean_text(text: str) -> str:
    return " ".join(MARKER.sub(" ", text.replace("\u200b", "")).split())


def _psalm(psalm: int, verse: int) -> list[tuple[int, int]]:
    """(psaume, verset) coptes pour un verset du lectionnaire ; liste vide si le passage manque dans la source."""
    if psalm == 8:  # verset 1 en deux versets
        return [(8, 1), (8, 2)] if verse == 1 else [(8, verse + 1)]
    if psalm <= 9 or psalm >= 148:
        return [(psalm, verse)]
    if psalm == 10:  # Psaumes 9 et 10 réunis
        return [(9, verse + 20)]
    if psalm == 13:
        return [(12, 1), (12, 2)] if verse == 1 else [(12, verse + 1)]
    if psalm == 68 and verse >= 13:
        return [(67, 13), (67, 14)] if verse == 13 else [(67, verse + 1)]
    if psalm == 114:
        return [(113, verse)]
    if psalm == 115:
        return [(113, verse + 8)] if verse <= 3 else [(114, verse - 3)]
    if psalm == 116:  # 116:10-19 (Psaume 115 de la Septante) absent de la source
        return [(115, verse)] if verse <= 9 else []
    if psalm == 147:
        return [(146, verse)] if verse <= 11 else [(147, verse - 11)]
    return [(psalm - 1, verse)]


def _source(book: int, chapter: int, verse: int) -> list[tuple[int, int]]:
    if book == PSALMS:
        return _psalm(chapter, verse)
    if book == JONAH:  # 1:17 y est le verset 2:1
        if chapter == 1 and verse == 17:
            return [(2, 1)]
        if chapter == 2:
            return [(2, verse + 1)]
    elif book == THESSALONIANS_1:  # chapitres 1 et 2 fondus en un seul, les suivants décalés
        if chapter == 1:
            return [(1, verse)] if verse <= 9 else []
        if chapter == 2:
            return [(1, verse)] if verse >= 10 else []
        return [(chapter - 1, verse)]
    elif book == SAMUEL_1:  # 23:29 y est le verset 24:1
        if chapter == 23 and verse == 29:
            return [(24, 1)]
        if chapter == 24:
            return [(24, verse + 1)]
    elif book == JOB:
        if chapter == 16 and verse >= 6:  # verset 6 en deux versets
            return [(16, 6), (16, 7)] if verse == 6 else [(16, verse + 1)]
        if chapter == 39 and verse > 30:  # 39:31-35 y est le début du chapitre 40
            return []
        if chapter == 40:
            return [(39, verse + 30)] if verse <= 5 else [(40, verse - 5)] if verse <= 24 else []
        if chapter == 41:  # le verset 11 y est fondu dans le 10
            if verse <= 8:
                return [(40, verse + 19)]
            return [(41, verse - 8)] if verse <= 10 else [] if verse == 11 else [(41, verse - 9)]
    return [(chapter, verse)]


# Deux versets du lectionnaire réunis en un seul en copte : (psaume, premier verset) -> début du second.
_SPLITS = {
    (13, 5): "ϯⲛⲁϩⲱⲥ ⲉ̀ⲡϭ̅ⲥ̅",
    (29, 10): "ⲡϭ̅ⲥ̅ ⲛⲁϯ ⲛ̀ⲟⲩϫⲟⲙ",
    (32, 10): "ⲟⲩⲛⲟϥ ⲉ̀ϫⲉⲛ ⲡϭ̅ⲥ̅",
}


def to_lectionary(verses: Verses) -> Verses:
    """Mêmes textes, rangés sous (livre, chapitre, verset) du lectionnaire."""
    books: dict[int, dict[int, int]] = {}
    for book, chapter, verse in verses:
        chapters = books.setdefault(book, {})
        chapters[chapter] = max(chapters.get(chapter, 0), verse)

    result: Verses = {}
    for book, chapters in books.items():
        # Un chapitre ou un verset de plus que la source : les découpages diffèrent de quelques unités au plus.
        for chapter in range(1, max(chapters) + 2):
            if book == PSALMS and chapter > 150:
                continue
            for verse in range(1, max(chapters.values()) + 10):
                keys = _source(book, chapter, verse)
                parts = [verses[(book, c, v)] for c, v in keys if (book, c, v) in verses]
                if parts:
                    result[(book, chapter, verse)] = clean_text(" ".join(parts))

    for (psalm, verse), start in _SPLITS.items():
        text = result.get((PSALMS, psalm, verse))
        if text is None:
            continue
        at = text.find(start)
        if at <= 0:
            raise ValueError(f"Psaume {psalm}:{verse} : début du verset suivant introuvable en copte")
        result[(PSALMS, psalm, verse)] = text[:at].strip()
        result[(PSALMS, psalm, verse + 1)] = text[at:].strip()
    return result
