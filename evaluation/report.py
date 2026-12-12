"""Agregation des scores RAGAS et rendu du rapport Markdown (sans dependance externe)."""

import math

METRIC_LABELS = [
    ("faithfulness", "Faithfulness (fidelite)"),
    ("answer_relevancy", "Answer relevancy (pertinence)"),
    ("context_precision", "Context precision"),
    ("context_recall", "Context recall"),
]


def _clean(value):
    if value is None:
        return None
    try:
        number = float(value)
    except (TypeError, ValueError):
        return None
    return None if math.isnan(number) else number


def aggregate(scores):
    """Moyenne par metrique en ignorant les valeurs absentes ou NaN (ex. contexte vide)."""
    result = {}
    for key, _label in METRIC_LABELS:
        values = [v for v in (_clean(score.get(key)) for score in scores) if v is not None]
        result[key] = (sum(values) / len(values)) if values else None
    return result


def _fmt(value):
    return "n/a" if value is None else f"{value:.3f}"


def render_markdown(*, mode_results, questions, backend_url, run_id, judge_model="gemini-3.5-flash-lite"):
    """mode_results : liste de dicts {mode, scores, aggregates, rows}."""
    lines = [
        "# Rapport d'evaluation RAGAS — NotebookMind",
        "",
        f"- Execution : `{run_id}`",
        f"- Backend : `{backend_url}`",
        f"- Questions : {len(questions)}",
        "",
        "## Scores moyens par mode",
        "",
        "| Mode | " + " | ".join(label for _key, label in METRIC_LABELS) + " | Reponses | Refus/echanges |",
        "|---|" + "---|" * (len(METRIC_LABELS) + 2),
    ]
    for entry in mode_results:
        rows = entry["rows"]
        answered = sum(1 for row in rows if row.get("status") == "COMPLETED")
        grounded = sum(1 for row in rows if row.get("grounded") is True)
        cells = [_fmt(entry["aggregates"].get(key)) for key, _label in METRIC_LABELS]
        lines.append(
            f"| {entry['mode']} | " + " | ".join(cells) + f" | {answered}/{len(rows)} | {grounded} sourcees |"
        )

    lines.extend([
        "",
        "## Detail par question",
        "",
        "### " + " / ".join(entry["mode"] for entry in mode_results),
        "",
        "| Question | Mode | " + " | ".join(key for key, _label in METRIC_LABELS) + " | Statut |",
        "|---|---|" + "---|" * (len(METRIC_LABELS) + 1),
    ])
    for index, question in enumerate(questions):
        for entry in mode_results:
            score = entry["scores"][index] if index < len(entry["scores"]) else {}
            row = entry["rows"][index] if index < len(entry["rows"]) else {}
            cells = [_fmt(_clean(score.get(key))) for key, _label in METRIC_LABELS]
            lines.append(
                f"| {question['id']} | {entry['mode']} | "
                + " | ".join(cells)
                + f" | {row.get('status', 'n/a')} |"
            )

    lines.extend([
        "",
        "## Lecture",
        "",
        "- **Faithfulness** : la reponse n'affirme que ce que les contextes contiennent.",
        "- **Answer relevancy** : la reponse repond bien a la question posee.",
        "- **Context precision** : les passages recuperes sont bien ceux qu'il fallait.",
        "- **Context recall** : les contextes recuperes couvrent bien la reponse de reference.",
        "- Une valeur `n/a` signifie que la metrique n'a pas pu etre calculee (par exemple",
        "  aucun contexte recupere par ce mode pour la question).",
        f"- Le juge est Gemini (`{judge_model}`) via RAGAS 0.4.4 ; les scores dependent du",
        "  modele juge et doivent etre compares entre modes a execution egale.",
        "- Les contextes juges sont les textes des documents cites par les sources : les extraits",
        "  publics sont tronques et ne representent pas tout le passage vu par le modele.",
        "",
    ])
    return "\n".join(lines)
