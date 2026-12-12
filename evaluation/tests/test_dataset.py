import json
from pathlib import Path

import pytest

from dataset import load_dataset


def write_dataset(tmp_path, lines):
    path = tmp_path / "dataset.jsonl"
    path.write_text("\n".join(lines), encoding="utf-8")
    return path


def valid_line(**overrides):
    row = {
        "id": "q1",
        "question": "Que garantit TCP ?",
        "expected_answer": "Une livraison fiable et ordonnee.",
        "reference_contexts": ["TCP garantit une livraison fiable et ordonnee."],
    }
    row.update(overrides)
    return json.dumps(row)


def test_load_valid_dataset(tmp_path):
    path = write_dataset(tmp_path, [valid_line(), "", valid_line(id="q2")])
    rows = load_dataset(path)
    assert [row["id"] for row in rows] == ["q1", "q2"]


def test_rejects_invalid_json(tmp_path):
    path = write_dataset(tmp_path, ["{pas json"])
    with pytest.raises(ValueError, match="JSON invalide"):
        load_dataset(path)


def test_rejects_missing_field(tmp_path):
    path = write_dataset(tmp_path, [json.dumps({"id": "q1", "question": "?"})])
    with pytest.raises(ValueError, match="expected_answer"):
        load_dataset(path)


def test_rejects_duplicate_id(tmp_path):
    path = write_dataset(tmp_path, [valid_line(), valid_line()])
    with pytest.raises(ValueError, match="duplique"):
        load_dataset(path)


def test_rejects_empty_dataset(tmp_path):
    path = write_dataset(tmp_path, ["", "  "])
    with pytest.raises(ValueError, match="vide"):
        load_dataset(path)


def test_real_dataset_is_consistent():
    path = Path(__file__).resolve().parent.parent / "dataset.jsonl"
    rows = load_dataset(path)
    assert len(rows) >= 6
    assert all(row["reference_contexts"] for row in rows)
