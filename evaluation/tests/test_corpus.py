from corpus import DOCUMENTS, document_text, reference_contexts_for, write_corpus


def test_write_corpus_creates_readable_docx(tmp_path):
    from docx import Document

    paths = write_corpus(tmp_path)
    assert [path.name for path in paths] == sorted(DOCUMENTS)
    for path in paths:
        document = Document(str(path))
        text = "\n".join(paragraph.text for paragraph in document.paragraphs)
        assert "TCP" in text or "processus" in text


def test_reference_contexts_match_dataset_expectations():
    # Chaque contexte de reference du dataset.jsonl doit exister tel quel dans le corpus.
    import json
    from pathlib import Path

    corpus_paragraphs = {p for paragraphs in DOCUMENTS.values() for p in paragraphs}
    dataset_path = Path(__file__).resolve().parent.parent / "dataset.jsonl"
    for line in dataset_path.read_text(encoding="utf-8").splitlines():
        if not line.strip():
            continue
        row = json.loads(line)
        for context in row["reference_contexts"]:
            assert context in corpus_paragraphs, f"contexte hors corpus pour {row['id']}"


def test_reference_contexts_for_searches_fragments():
    matches = reference_contexts_for(["dns", "adresses ip"])
    assert len(matches) == 1
    assert "DNS" in matches[0]


def test_document_text_by_filename():
    text = document_text("reseaux.docx")
    assert text is not None
    assert "TCP" in text and "DNS" in text
    assert document_text("inconnu.docx") is None
