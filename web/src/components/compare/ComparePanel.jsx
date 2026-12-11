import { useState } from 'react'
import { retrievalApi } from '../../api/retrieval.js'
import { isApiError } from '../../api/client.js'
import Badge from '../ui/Badge.jsx'
import EmptyState from '../ui/EmptyState.jsx'
import ErrorBanner from '../ui/ErrorBanner.jsx'
import Spinner from '../ui/Spinner.jsx'
import { formatDuration, modeLabel, pageLabel } from '../../utils/format.js'

const STATUS_META = {
  OK: { label: 'Preuves trouvees', tone: 'success' },
  EMPTY: { label: 'Aucune preuve', tone: 'warning' },
  VECTOR_UNAVAILABLE: { label: 'Vectoriel indisponible', tone: 'danger' },
  GRAPH_DISABLED: { label: 'Graphe desactive', tone: 'neutral' },
  GRAPH_NOT_INDEXED: { label: 'Graphe non indexe', tone: 'warning' },
  ERROR: { label: 'Erreur', tone: 'danger' },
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
          Vectoriel {mode.vectorUsed ? 'utilise' : 'non utilise'}
        </span>
        <span className={mode.graphUsed ? 'flag on' : 'flag off'}>
          Graphe {mode.graphUsed ? 'utilise' : 'non utilise'}
        </span>
      </div>

      <div className="compare-counts">
        <span>
          <strong>{mode.chunkCount ?? chunks.length}</strong> passages
        </span>
        <span>
          <strong>{mode.factCount ?? facts.length}</strong> faits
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
          <h4>Faits du graphe</h4>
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
      setFieldError('Ecrivez une question avant de comparer.')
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
          : { message: 'La comparaison des modes a echoue.' },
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
          <h2>Comparaison des modes</h2>
          <p>
            Comparez, pour une meme question, les preuves retrouvees par RAG, GraphRAG et
            Hybride. La comparaison porte sur le retrieval : aucune reponse n’est generee.
          </p>
        </div>
      </header>

      {error ? (
        <ErrorBanner
          title="Comparaison impossible"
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
            placeholder="Que garantit le protocole TCP ?"
            rows={2}
            maxLength={4000}
            disabled={loading}
          />
          {fieldError ? <small className="field-error">{fieldError}</small> : null}
        </label>
        <button type="submit" className="button primary" disabled={loading}>
          {loading ? 'Comparaison…' : 'Comparer les modes'}
        </button>
      </form>

      {loading ? (
        <div className="compare-loading">
          <Spinner size="lg" />
          <p>
            Un seul embedding est calcule puis reutilise par RAG et Hybride. Le graphe est
            interroge s’il est indexe.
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
          title="Aucune comparaison"
          description="Posez une question pour visualiser les passages et les faits retenus par chaque mode de recuperation."
        />
      ) : null}
    </div>
  )
}
