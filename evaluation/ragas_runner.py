"""RAGAS evaluation of one mode, from the rows collected by the harness.

In RAGAS 0.4.4, `evaluate()` expects the legacy metrics (`ragas.metrics`, e.g.
`Faithfulness()`) paired with an LLM and embeddings through the LangChain wrappers;
the `ragas.metrics.collections` metrics (new BaseMetric system) are rejected by
`evaluate()` in this version. Lazy imports: unit tests need neither the judge
model nor the network.
"""

import warnings

REFUSAL_TEXT = "I don't know; this information is not present in the documents."


def build_samples(rows):
    """Build RAGAS SingleTurnSample objects from the collected rows."""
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
    """Run RAGAS (faithfulness, answer relevancy, context precision/recall) for one mode."""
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
            if isinstance(value, float) and value != value:  # NaN -> None (valid JSON)
                cleaned[key] = None
            else:
                cleaned[key] = value
        scores.append(cleaned)
    return scores, aggregate(scores)
