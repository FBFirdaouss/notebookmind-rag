import { useState } from 'react'
import { retrievalApi } from '../../api/retrieval.js'
import { isApiError } from '../../api/client.js'
import Badge from '../ui/Badge.jsx'
import EmptyState from '../ui/EmptyState.jsx'
import ErrorBanner from '../ui/ErrorBanner.jsx'
import Spinner from '../ui/Spinner.jsx'
import { formatDuration, modeLabel, pageLabel } from '../../utils/format.js'

const STATUS_META = {
  OK: { label: 'Evidence found', tone: 'success' },
  EMPTY: { label: 'No evidence', tone: 'warning' },
  VECTOR_UNAVAILABLE: { label: 'Vector unavailable', tone: 'danger' },
  GRAPH_DISABLED: { label: 'Graph disabled', tone: 'neutral' },
  GRAPH_NOT_INDEXED: { label: 'Graph not indexed', tone: 'warning' },
  ERROR: { label: 'Error', tone: 'danger' },
}

const MODE_ORDER = ['RAG', 'GRAPH_RAG', 'HYBRID']

function statusMeta(status) {
  return STATUS_META[status] || { label: status || 'Inconnu', tone: 'neutral' }
}

function ModeCard({ mode }) {
  const meta = statusMeta(mode.status)
  const chunks = mode.chunks || []
  const facts = mode.facts || []

  return (
    <article className={`compare-card compare-${mode.mode?.toLowerCase()}`}>
      <header className="compare-card-head">
        <div>
          <h3>{modeLabel(mode.mode)}</h3>
          <Badge tone={meta.tone}>{meta.label}</Badge>
        </div>
        <span className="compare-latency">{formatDuration(mode.latencyMs)}</span>
      </header>

      <div className="compare-flags">
        <span className={mode.vectorUsed ? 'flag on' : 'flag off'}>
          Vector {mode.vectorUsed ? 'used' : 'not used'}
        </span>
        <span className={mode.graphUsed ? 'flag on' : 'flag off'}>
          Graph {mode.graphUsed ? 'used' : 'not used'}
        </span>
      </div>

      <div className="compare-counts">
        <span>
          <strong>{mode.chunkCount ?? chunks.length}</strong> passages
        </span>
        <span>
          <strong>{mode.factCount ?? facts.length}</strong> facts
        </span>
      </div>

      {mode.message ? <p className="compare-message">{mode.message}</p> : null}

      {chunks.length > 0 ? (
        <section className="compare-section">
          <h4>Passages</h4>
          <ul className="compare-passages">
            {chunks.map((chunk, index) => (
              <li key={`${chunk.chunkId || index}-${index}`}>
                <div className="compare-passage-head">
                  <strong title={chunk.filename}>
                    {chunk.filename || 'Document'}
                  </strong>
                  <span>{pageLabel(chunk.pageStart, chunk.pageEnd)}</span>
                  {typeof chunk.score === 'number' ? (
                    <span className="compare-score">{chunk.score.toFixed(4)}</span>
                  ) : null}
                </div>
                <p>{chunk.excerpt}</p>
              </li>
            ))}
          </ul>
        </section>
      ) : null}

      {facts.length > 0 ? (
        <section className="compare-section">
          <h4>Graph facts</h4>
          <ul className="compare-facts">
            {facts.map((fact, index) => (
              <li key={`fact-${index}`}>
                <span>{fact.text}</span>
                {fact.sourceIndexes?.length > 0 ? (
                  <span className="compare-fact-sources">
                    {fact.sourceIndexes.map((sourceIndex) => `[S${sourceIndex}]`).join(' ')}
                  </span>
                ) : null}
              </li>
            ))}
          </ul>
        </section>
      ) : null}

      {mode.status !== 'OK' && chunks.length === 0 && facts.length === 0 ? (
        <p className="compare-empty">
          Ce mode n’a produit aucun element exploitable pour cette question.
        </p>
      ) : null}
    </article>
  )
}

export default function ComparePanel({ notebook }) {
  const [question, setQuestion] = useState('')
  const [result, setResult] = useState(null)
  const [loading, setLoading] = useState(false)
  const [error, setError] = useState(null)
  const [fieldError, setFieldError] = useState(null)

  const submit = async (event) => {
    event.preventDefault()
    const trimmed = question.trim()
    if (!trimmed) {
      setFieldError('Write a question before comparing.')
      return
    }
    setFieldError(null)
    setError(null)
    setLoading(true)
    try {
      const response = await retrievalApi.compare(notebook.id, trimmed)
      setResult(response)
    } catch (caught) {
      setError(
        isApiError(caught)
          ? caught
          : { message: 'The mode comparison failed.' },
      )
    } finally {
      setLoading(false)
    }
  }

  const orderedModes = result
    ? [...(result.modes || [])].sort(
        (a, b) => MODE_ORDER.indexOf(a.mode) - MODE_ORDER.indexOf(b.mode),
      )
    : []

  return (
    <div className="panel compare-panel">
      <header className="panel-header">
        <div>
          <h2>Mode comparison</h2>
          <p>
            Compare, for the same question, the evidence found by RAG, GraphRAG and
            Hybrid. The comparison covers retrieval only: no answer is generated.
          </p>
        </div>
      </header>

      {error ? (
        <ErrorBanner
          title="Comparison failed"
          message={error.message}
          violations={error.violations}
          traceId={error.traceId}
        />
      ) : null}

      <form className="compare-form" onSubmit={submit}>
        <label className="field">
          <span>Question</span>
          <textarea
            value={question}
            onChange={(event) => setQuestion(event.target.value)}
            placeholder="What does the TCP protocol guarantee?"
            rows={2}
            maxLength={4000}
            disabled={loading}
          />
          {fieldError ? <small className="field-error">{fieldError}</small> : null}
        </label>
        <button type="submit" className="button primary" disabled={loading}>
          {loading ? 'Comparison…' : 'Compare modes'}
        </button>
      </form>

      {loading ? (
        <div className="compare-loading">
          <Spinner size="lg" />
          <p>
            A single embedding is computed, then reused by RAG and Hybrid. The graph is
            queried if it is indexed.
          </p>
        </div>
      ) : null}

      {!loading && result ? (
        <>
          <div className="compare-meta">
            <span>
              Question : <strong>{result.question}</strong>
            </span>
            <span>k = {result.rrfK}</span>
            <span>poids graphe = {result.graphWeight}</span>
          </div>
          <div className="compare-grid">
            {orderedModes.map((mode) => (
              <ModeCard key={mode.mode} mode={mode} />
            ))}
          </div>
          <p className="compare-note">
            Le score n’est comparable qu’a l’interieur d’un meme mode : similarite cosinus
            pour RAG, score de fusion RRF pour Hybride, score neutre pour GraphRAG.
          </p>
        </>
      ) : null}

      {!loading && !result && !error ? (
        <EmptyState
          icon="⇄"
          title="No comparison yet"
          description="Ask a question to see the passages and facts selected by each retrieval mode."
        />
      ) : null}
    </div>
  )
}
