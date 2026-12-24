# Sources des textes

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
| Copte | Bible copte bohaïrique (partielle : environ 6 % des versets cités manquent) | Texte traditionnel |
| Anglais | **NKJV** (New King James Version) | **© Thomas Nelson, sous copyright.** Choix d'Antoine (2026-11-25) : garder la NKJV de la base Katameros. Avant une publication sur le Play Store, il faudra une autorisation de l'éditeur ou un remplacement par une version du domaine public (KJV, WEB). |

Lacunes connues (avertissements du validateur, pas des erreurs) :
- Daniel 14 (Bel et le dragon) est absent des Bibles source.
- Quelques versets diffèrent à cause de la versification (Psaume 13, 1 Maccabées).
- La Bible copte est incomplète. Pour les psaumes, seuls 116:10-19 et 101:9 manquent parmi les versets cités ; l'application signale alors « Texte copte indisponible ».
- La Bible copte suit la numérotation de la Septante (Psaume 22 = Psaume 23 du lectionnaire). `scripts/coptic_versification.py` la ramène à celle du lectionnaire à l'import (Psaumes, Jonas, Job 16, 1 Samuel 23-24, 1 Thessaloniciens) et retire les repères « (8) » du texte.

## Synaxaire
Français, anglais et arabe, repris de katameros-api. Les identifiants `id` (StoryId) sont communs aux trois langues. Le nombre de commémorations diffère pour une douzaine de jours selon la langue.

## Difnar
- **Source** : traduction française du Difnar par Antoine, dépôt privé [asel-hue/difnar-francais](https://github.com/asel-hue/difnar-francais) (`source/difnar-MM-*.md`), d'après le texte arabe de St-Takla.org et l'édition copte-arabe. Import au commit `bdb561f` (2 décembre 2026).
- **Import** : `scripts/import_difnar.py` clone le dépôt dans `.import/difnar-francais` (ou `--source DOSSIER`) et écrit `assets/katameros/difnar/MM.json` (copte, arabe, français ; notes du traducteur retirées). Relancer ensuite `scripts/validate_content.py --write`.
- **Diffusion** : la fiche du livre indique que l'autorisation de diffuser la traduction reste à confirmer.

## Polices
Noto Sans Coptic, sous licence SIL OFL 1.1 (`app/src/main/assets/licenses/OFL-NotoSansCoptic.txt`).
