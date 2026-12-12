"""Harness d'evaluation complete :

1. genere le corpus DOCX, cree un utilisateur et un notebook d'evaluation dedies,
2. importe les documents et attend READY + graphe INDEXED,
3. pose chaque question du dataset dans chaque mode via le chat asynchrone reel,
4. evalue les reponses avec RAGAS (juge Gemini) sauf avec --skip-ragas,
5. ecrit results.jsonl, metrics.json et report.md dans le dossier de sortie.

Exemples :
    python evaluation/run_eval.py
    python evaluation/run_eval.py --modes RAG --limit 2 --skip-ragas
    python evaluation/run_eval.py --from-results evaluation/runs/<id>/results.jsonl

Une erreur RAGAS sur un mode est consignée dans metrics.json et n'interrompt pas les autres
modes ; le code de sortie vaut alors 1. --from-results rejoue uniquement l'evaluation sur une
collecte deja realisee (aucun appel backend).
"""

import argparse
import json
import os
import sys
import tempfile
import time
from datetime import datetime, timezone
from pathlib import Path

HERE = Path(__file__).resolve().parent
if str(HERE) not in sys.path:
    sys.path.insert(0, str(HERE))

from client import NotebookMindClient  # noqa: E402
from corpus import document_text, write_corpus  # noqa: E402
from dataset import load_dataset  # noqa: E402
from report import aggregate, render_markdown  # noqa: E402

VALID_MODES = ("RAG", "GRAPH_RAG", "HYBRID")


def parse_args(argv=None):
    parser = argparse.ArgumentParser(description="Evaluation RAGAS de NotebookMind")
    parser.add_argument(
        "--backend-url",
        default=os.environ.get("NOTEBOOKMIND_URL", "http://localhost:8080"),
    )
    parser.add_argument("--dataset", default=str(HERE / "dataset.jsonl"))
    parser.add_argument(
        "--modes",
        default="RAG,GRAPH_RAG,HYBRID",
        help="Modes separes par des virgules (defaut : les trois).",
    )
    parser.add_argument("--limit", type=int, default=None, help="Limiter le nombre de questions.")
    parser.add_argument(
        "--skip-ragas",
        action="store_true",
        help="Collecter les reponses sans lancer le juge RAGAS.",
    )
    parser.add_argument(
        "--from-results",
        default=None,
        help="Rejouer l'evaluation depuis un results.jsonl deja collecte (sans backend).",
    )
    parser.add_argument(
        "--keep-notebook",
        action="store_true",
        help="Ne pas supprimer le notebook d'evaluation a la fin.",
    )
    parser.add_argument("--out-dir", default=None)
    parser.add_argument(
        "--judge-model",
        default=os.environ.get("GEMINI_CHAT_MODEL", "gemini-3.5-flash-lite"),
    )
    return parser.parse_args(argv)


def collect_rows(client, notebook_id, conversation_id, questions, modes):
    rows_by_mode = {mode: [] for mode in modes}
    for mode in modes:
        for question in questions:
            print(f"[{mode}] {question['id']}...", flush=True)
            try:
                answer = client.ask_and_wait(
                    conversation_id, question["question"], mode
                )
                sources = answer.get("sources") or []
                # Les extraits publics sont tronques (~300 caracteres) alors que la generation
                # voit le chunk entier : pour juger sur la meme evidence, on passe le texte
                # integral des documents cites (corpus court, un chunk par document en pratique).
                # Les extraits bruts restent consignes dans source_excerpts.
                contexts = []
                seen_files = set()
                for source in sources:
                    filename = source.get("filename") or ""
                    full_text = document_text(filename)
                    if full_text and filename not in seen_files:
                        contexts.append(full_text)
                        seen_files.add(filename)
                if not contexts:
                    contexts = [s.get("excerpt", "") for s in sources]
                rows_by_mode[mode].append(
                    {
                        "id": question["id"],
                        "mode": mode,
                        "question": question["question"],
                        "expected_answer": question["expected_answer"],
                        "reference_contexts": question["reference_contexts"],
                        "response": answer.get("content") or "",
                        "contexts": contexts,
                        "source_excerpts": [s.get("excerpt", "") for s in sources],
                        "source_files": [s.get("filename") for s in sources],
                        "status": answer.get("status"),
                        "grounded": answer.get("grounded"),
                        "error_code": answer.get("errorCode"),
                        "error_message": answer.get("errorMessage"),
                    }
                )
            except Exception as error:  # noqa: BLE001 - on consigne et on continue
                rows_by_mode[mode].append(
                    {
                        "id": question["id"],
                        "mode": mode,
                        "question": question["question"],
                        "expected_answer": question["expected_answer"],
                        "reference_contexts": question["reference_contexts"],
                        "response": "",
                        "contexts": [],
                        "source_excerpts": [],
                        "source_files": [],
                        "status": "COLLECTION_FAILED",
                        "grounded": None,
                        "error_code": type(error).__name__,
                        "error_message": str(error),
                    }
                )
    return rows_by_mode


def load_collected_rows(path, modes):
    """Relit un results.jsonl : retourne (questions dedupliquees, lignes par mode)."""
    rows_by_mode = {mode: [] for mode in modes}
    questions = []
    seen = set()
    for line in Path(path).read_text(encoding="utf-8").splitlines():
        if not line.strip():
            continue
        row = json.loads(line)
        if row.get("mode") not in rows_by_mode:
            continue
        rows_by_mode[row["mode"]].append(row)
        if row["id"] not in seen:
            seen.add(row["id"])
            questions.append(
                {"id": row["id"], "question": row["question"], "expected_answer": row.get("expected_answer", "")}
            )
    if not any(rows_by_mode.values()):
        raise ValueError(f"Aucune ligne exploitable dans {path} pour les modes {modes}.")
    return questions, rows_by_mode


def evaluate_rows(rows_by_mode, modes, questions, backend_url, run_id, out_dir, skip_ragas, judge_model):
    """Lance RAGAS par mode (erreurs consignées, jamais bloquantes) et ecrit les livrables."""
    mode_results = []
    metrics_payload = {
        "run_id": run_id,
        "backend_url": backend_url,
        "judge_model": None if skip_ragas else judge_model,
        "modes": {},
    }
    had_error = False
    for mode in modes:
        rows = rows_by_mode[mode]
        ragas_error = None
        if skip_ragas:
            scores, aggregates = [], aggregate([])
        else:
            print(f"Evaluation RAGAS du mode {mode}...", flush=True)
            try:
                from ragas_runner import evaluate_mode

                scores, aggregates = evaluate_mode(
                    rows,
                    api_key=os.environ["GEMINI_API_KEY"],
                    model=judge_model,
                )
            except Exception as error:  # noqa: BLE001 - consigne puis on continue
                had_error = True
                ragas_error = f"{type(error).__name__}: {error}"
                print(f"ERREUR RAGAS ({mode}) : {ragas_error}", file=sys.stderr)
                scores, aggregates = [], aggregate([])
        mode_results.append(
            {"mode": mode, "scores": scores, "aggregates": aggregates, "rows": rows}
        )
        metrics_payload["modes"][mode] = {
            "aggregates": aggregates,
            "scores": scores,
            "ragas_error": ragas_error,
        }

    (out_dir / "metrics.json").write_text(
        json.dumps(metrics_payload, ensure_ascii=False, indent=2), encoding="utf-8"
    )
    (out_dir / "report.md").write_text(
        render_markdown(
            mode_results=mode_results,
            questions=questions,
            backend_url=backend_url,
            run_id=run_id,
            judge_model="aucun (--skip-ragas)" if skip_ragas else judge_model,
        ),
        encoding="utf-8",
    )
    print(f"Rapport : {out_dir / 'report.md'}")
    return had_error


def main(argv=None):
    args = parse_args(argv)
    modes = [m.strip().upper() for m in args.modes.split(",") if m.strip()]
    invalid = [m for m in modes if m not in VALID_MODES]
    if invalid:
        print(f"Modes invalides : {invalid}. Attendus : {VALID_MODES}", file=sys.stderr)
        return 2
    if not args.skip_ragas and not os.environ.get("GEMINI_API_KEY"):
        print(
            "GEMINI_API_KEY est requise pour le juge RAGAS (ou utilisez --skip-ragas).",
            file=sys.stderr,
        )
        return 2

    run_id = datetime.now(timezone.utc).strftime("%Y%m%dT%H%M%SZ")
    client = None
    notebook_id = None
    try:
        if args.from_results:
            questions, rows_by_mode = load_collected_rows(args.from_results, modes)
            out_dir = (
                Path(args.out_dir)
                if args.out_dir
                else Path(args.from_results).resolve().parent
            )
            run_id = out_dir.name
        else:
            questions = load_dataset(args.dataset)
            if args.limit:
                questions = questions[: args.limit]
            out_dir = Path(args.out_dir) if args.out_dir else HERE / "runs" / run_id
            out_dir.mkdir(parents=True, exist_ok=True)

            client = NotebookMindClient(args.backend_url)
            print(f"Backend : {client.health()}")
            email = f"eval-{run_id.lower()}@notebookmind.local"
            client.register_eval_user(email)
            notebook = client.create_notebook(f"Evaluation RAGAS {run_id}")
            notebook_id = notebook["id"]
            print(f"Notebook d'evaluation : {notebook_id}")

            with tempfile.TemporaryDirectory(prefix="notebookmind-eval-corpus-") as tmp:
                for path in write_corpus(tmp):
                    uploaded = client.upload_document(notebook_id, path)
                    print(f"Importe : {uploaded.get('filename')} ({uploaded.get('status')})")

            documents = client.wait_documents_ready(notebook_id)
            print(f"Documents READY : {len(documents)}")
            graph_status = client.wait_graph_indexed(notebook_id)
            print(f"Graphe : {graph_status}")

            conversation = client.create_conversation(notebook_id)
            rows_by_mode = collect_rows(
                client, notebook_id, conversation["id"], questions, modes
            )

            with open(out_dir / "results.jsonl", "w", encoding="utf-8") as handle:
                for mode in modes:
                    for row in rows_by_mode[mode]:
                        handle.write(json.dumps(row, ensure_ascii=False) + "\n")

        out_dir.mkdir(parents=True, exist_ok=True)
        had_error = evaluate_rows(
            rows_by_mode,
            modes,
            questions,
            args.backend_url,
            run_id,
            out_dir,
            args.skip_ragas,
            args.judge_model,
        )
        return 1 if had_error else 0
    finally:
        if notebook_id and not args.keep_notebook and client is not None:
            try:
                client.delete_notebook(notebook_id)
                print("Notebook d'evaluation supprime.")
            except Exception as error:  # noqa: BLE001
                print(f"Nettoyage impossible : {error}", file=sys.stderr)
        if client is not None:
            client.close()


if __name__ == "__main__":
    raise SystemExit(main())
