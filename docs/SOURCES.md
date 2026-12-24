# Sources des textes

L'écran « Sources et licences » du menu latéral (`ui/SourcesActivity.kt`) reprend ces attributions : le mettre à jour avec cette page. Les textes des licences sont dans `app/src/main/assets/licenses/`.

## Katameros (lectures) et Synaxaire
- **Source** : base SQLite `Core/KatamerosDatabase.db` du projet [pierresaid/katameros-api](https://github.com/pierresaid/katameros-api), sous licence MIT (Copyright (c) 2022 katameros). L'import est figé sur le commit noté dans `.import/katameros-api/COMMIT`.
- **Accord** : confirmé par Antoine le 2026-11-25. Les textes sont publics et ses documents (Drive, Gmail) en contiennent une copie.
- **Import** : `scripts/import_katameros.py` génère `app/src/main/assets/katameros/`. Le choix des lectures du jour est porté en Kotlin (`core-liturgy/DaySelector.kt`) à partir de `LectionaryRepository`, `FeastsFactory` et `SpecialCases`.
- **Fêtes à lectures propres** (Semaine sainte, Croix, Ninive, Nativité…) : leur structure est capturée une fois depuis l'API publique avec `scripts/capture_feasts.py`, dans `scripts/data/feasts.json`. Ce fichier ne contient que des références, aucun texte.

## Bibles
| Langue | Version | Statut |
|---|---|---|
| Français | Louis Segond 1910 | Domaine public |
| Arabe | Van Dyck (avec diacritiques) | Domaine public |
| Copte | Bible copte bohaïrique (partielle : environ 5 % des versets cités manquent) | Texte traditionnel ; complément Coptic SCRIPTORIUM sous **CC-BY 4.0** (attribution obligatoire) |
| Anglais | **NKJV** (New King James Version) | **© Thomas Nelson, sous copyright.** Choix d'Antoine (2026-11-25) : garder la NKJV de la base Katameros. Avant une publication sur le Play Store, il faudra une autorisation de l'éditeur ou un remplacement par une version du domaine public (KJV, WEB). |

Lacunes connues (avertissements du validateur, pas des erreurs) :
- Daniel 14 (Bel et le dragon) est absent des Bibles source.
- Quelques versets diffèrent à cause de la versification (Psaume 13, 1 Maccabées).
- La Bible copte est incomplète. L'application signale alors « Texte copte indisponible ». Restent sans source numérique fiable : Tobie (inexistant en bohaïrique), et les passages de Josué, 1-2 Samuel, 1-2 Rois, Siracide et Proverbes 30 connus seulement par des éditions du XIXe siècle (Lagarde, Tuki), non transcrites. Ne pas les recopier sans relecture par un connaisseur.
- Certains versets n'existent pas dans le texte bohaïrique lui-même : Marc 9:44 et 46, Luc 17:36, Actes 8:37, 24:7 et 28:29, Lamentations 3:29. Job 41:11 y est fondu dans 41:10.
- Références du lectionnaire à vérifier, dans toutes les langues : Ézéchiel 21:33-37 (le chapitre s'arrête à 32) et Psaume 101:9 (il a 8 versets)
- La Bible copte suit la numérotation de la Septante (Psaume 22 = Psaume 23 du lectionnaire). `scripts/coptic_versification.py` la ramène à celle du lectionnaire à l'import (Psaumes, Jonas, Job 16 et 39-41, 1 Samuel 23-24, 1 Thessaloniciens) et retire les repères « (8) » du texte.

### Complément copte
- **Source** : [Coptic SCRIPTORIUM](https://github.com/CopticScriptorium/corpora), corpus `bohairic.ot` et `bohairic.nt`, licence CC-BY 4.0 ; texte de Marcion et Hany Takla, annotation de Nina Speranskaja, Nicholas Wagner et Amir Zeldes.
- **Passages** : Psaume 116:10-19, Job 12:25, 24:25 et 29:25, Daniel 6, 7 et 14, 2 Jean, 3 Jean, Jude. Ils ne remplacent jamais un verset déjà présent.
- **Contrôle** : 2 Jean, 3 Jean et Jude sont identiques, lettre pour lettre, à l'[édition d'eBible.org](https://ebible.org/copbhc/copyright.htm) (domaine public). Ces trois épîtres n'ont pas d'accents (jinkim) dans la source. Les espaces entre les mots ont été adaptées, aucune lettre n'a été modifiée.
- **Import** : `scripts/import_coptic_supplement.py` écrit `scripts/data/coptic_supplement.json`, que `import_katameros.py` fusionne. L'attribution est aussi livrée dans `assets/licenses/CC-BY-CopticScriptorium.txt`.

## Synaxaire
Français, anglais et arabe, repris de katameros-api. Les identifiants `id` (StoryId) sont communs aux trois langues. Le nombre de commémorations diffère pour une douzaine de jours selon la langue.

## Difnar
- **Source** : traduction française du Difnar par Antoine, dépôt privé [asel-hue/difnar-francais](https://github.com/asel-hue/difnar-francais) (`source/difnar-MM-*.md`), d'après le texte arabe de St-Takla.org et l'édition copte-arabe. Import au commit `bdb561f` (2 décembre 2026).
- **Import** : `scripts/import_difnar.py` clone le dépôt dans `.import/difnar-francais` (ou `--source DOSSIER`) et écrit `assets/katameros/difnar/MM.json` (copte, arabe, français ; notes du traducteur retirées). Relancer ensuite `scripts/validate_content.py --write`.
- **Diffusion** : la fiche du livre indique que l'autorisation de diffuser la traduction reste à confirmer.

## Polices
Noto Sans Coptic, sous licence SIL OFL 1.1 (`app/src/main/assets/licenses/OFL-NotoSansCoptic.txt`).
