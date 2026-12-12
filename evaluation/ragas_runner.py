"""Evaluation RAGAS d'un mode, a partir des lignes collectees par le harness.

En RAGAS 0.4.4, `evaluate()` attend des metriques historiques (`ragas.metrics`, ex.
`Faithfulness()`) associees a un LLM et des embeddings via les wrappers LangChain ; les
metriques `ragas.metrics.collections` (nouveau systeme BaseMetric) sont rejetees par
`evaluate()` dans cette version. Import paresseux : les tests unitaires n'ont besoin ni du
juge ni du reseau.
"""

import warnings

REFUSAL_TEXT = "Je ne sais pas, l'information n'est pas presente dans les documents."


def build_samples(rows):
    """Construit les SingleTurnSample RAGAS depuis les lignes collectees."""
    from ragas import SingleTurnSample

    samples = []
    for row in rows:
        samples.append(
            SingleTurnSample(
                user_input=row["question"],
                retrieved_contexts=row.get("contexts") or [],
                reference_contexts=row.get("reference_contexts") or [],
                response=row.get("response") or REFUSAL_TEXT,
                reference=row.get("expected_answer") or "",
            )
        )
    return samples


def _embedding_model_name(embedding_model):
    return embedding_model if embedding_model.startswith("models/") else f"models/{embedding_model}"


def evaluate_mode(rows, api_key, model="gemini-3.5-flash-lite", embedding_model="gemini-embedding-001"):
    """Lance RAGAS (fidelite, pertinence, precision et rappel de contexte) pour un mode."""
    from langchain_google_genai import ChatGoogleGenerativeAI, GoogleGenerativeAIEmbeddings
    from ragas import EvaluationDataset, evaluate
    from ragas.embeddings import LangchainEmbeddingsWrapper
    from ragas.llms import LangchainLLMWrapper

    with warnings.catch_warnings():
        warnings.filterwarnings("ignore", category=DeprecationWarning)
        from ragas.metrics import (
            AnswerRelevancy,
            ContextPrecision,
            ContextRecall,
            Faithfulness,
        )

    from report import aggregate

    llm = LangchainLLMWrapper(
        ChatGoogleGenerativeAI(model=model, google_api_key=api_key)
    )
    embeddings = LangchainEmbeddingsWrapper(
        GoogleGenerativeAIEmbeddings(
            model=_embedding_model_name(embedding_model), google_api_key=api_key
        )
    )
    metrics = [Faithfulness(), AnswerRelevancy(), ContextPrecision(), ContextRecall()]
    dataset = EvaluationDataset(samples=build_samples(rows))
    result = evaluate(
        dataset,
        metrics=metrics,
        llm=llm,
        embeddings=embeddings,
        raise_exceptions=False,
        show_progress=False,
    )
    scores = []
    for score in result.scores:
        cleaned = {}
        for key, value in dict(score).items():
            if isinstance(value, float) and value != value:  # NaN -> None (JSON valide)
                cleaned[key] = None
            else:
                cleaned[key] = value
        scores.append(cleaned)
    return scores, aggregate(scores)
