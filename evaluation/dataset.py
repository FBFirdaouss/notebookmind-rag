"""Chargement et validation du dataset d'evaluation (JSONL)."""

import json
from pathlib import Path


def load_dataset(path):
    """Charge un fichier JSONL et valide le schema minimal de chaque ligne."""
    rows = []
    seen_ids = set()
    for line_number, line in enumerate(Path(path).read_text(encoding="utf-8").splitlines(), start=1):
        if not line.strip():
            continue
        try:
            row = json.loads(line)
        except json.JSONDecodeError as error:
            raise ValueError(f"Ligne {line_number} : JSON invalide ({error}).") from error
        for field in ("id", "question", "expected_answer", "reference_contexts"):
            if field not in row or row[field] in (None, "", []):
                raise ValueError(f"Ligne {line_number} : champ '{field}' manquant ou vide.")
        if not isinstance(row["reference_contexts"], list) or not all(
            isinstance(ctx, str) and ctx.strip() for ctx in row["reference_contexts"]
        ):
            raise ValueError(
                f"Ligne {line_number} : 'reference_contexts' doit etre une liste de textes non vides."
            )
        if row["id"] in seen_ids:
            raise ValueError(f"Ligne {line_number} : identifiant duplique '{row['id']}'.")
        seen_ids.add(row["id"])
        rows.append(row)
    if not rows:
        raise ValueError("Le dataset est vide.")
    return rows
