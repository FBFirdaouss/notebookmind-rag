import math

from report import aggregate, render_markdown


def test_aggregate_ignores_nan_and_missing():
    scores = [
        {"faithfulness": 0.8, "answer_relevancy": float("nan")},
        {"faithfulness": 1.0, "answer_relevancy": 0.5},
        {"faithfulness": None},
    ]
    aggregates = aggregate(scores)
    assert aggregates["faithfulness"] == 0.9
    assert aggregates["answer_relevancy"] == 0.5
    assert aggregates["context_precision"] is None
    assert all(not math.isnan(v) for v in aggregates.values() if v is not None)


def test_render_markdown_contains_modes_and_metrics():
    questions = [{"id": "q1", "question": "?"}]
    rows = [{"status": "COMPLETED", "grounded": True}, {"status": "FAILED", "grounded": None}]
    mode_results = [
        {
            "mode": "RAG",
            "scores": [{"faithfulness": 1.0, "answer_relevancy": 0.9}],
            "aggregates": aggregate([{"faithfulness": 1.0, "answer_relevancy": 0.9}]),
            "rows": rows[:1],
        },
        {
            "mode": "GRAPH_RAG",
            "scores": [{}],
            "aggregates": aggregate([]),
            "rows": rows[1:],
        },
    ]
    markdown = render_markdown(
        mode_results=mode_results,
        questions=questions,
        backend_url="http://localhost:8080",
        run_id="20260101T120000Z",
        judge_model="gemini-3.5-flash-lite",
    )
    assert "# Rapport d'evaluation RAGAS" in markdown
    assert "gemini-3.5-flash-lite" in markdown
    assert "20260101T120000Z" in markdown
    assert "| RAG | 1.000 |" in markdown
    assert "| GRAPH_RAG | n/a |" in markdown
    assert "q1" in markdown
