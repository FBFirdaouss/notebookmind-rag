import { useCallback, useEffect, useMemo, useRef, useState } from 'react'
import { graphApi } from '../../api/graph.js'
import { isApiError } from '../../api/client.js'
import { useInterval } from '../../hooks/useInterval.js'
import Badge from '../ui/Badge.jsx'
import ConfirmDialog from '../ui/ConfirmDialog.jsx'
import EmptyState from '../ui/EmptyState.jsx'
import ErrorBanner from '../ui/ErrorBanner.jsx'
import { PageLoader } from '../ui/Spinner.jsx'
import Spinner from '../ui/Spinner.jsx'
import GraphCanvas from './GraphCanvas.jsx'
import { graphStatusLabel, statusTone } from '../../utils/format.js'

const DEPTHS = [1, 2]

function toApiFailure(caught, fallback) {
  return isApiError(caught) ? caught : { message: fallback }
}

function overviewView(graph) {
  if (!graph) {
    return { kind: 'overview', nodes: [], edges: [], truncated: false, centerId: null }
  }
  return {
    kind: 'overview',
    nodes: graph.nodes || [],
    edges: graph.edges || [],
    truncated: Boolean(graph.truncated),
    centerId: null,
  }
}

export default function GraphPanel({ notebook, onNotebookChanged }) {
  const [graph, setGraph] = useState(null)
  const [view, setView] = useState(overviewView(null))
  const [selectedId, setSelectedId] = useState(null)
  const [loading, setLoading] = useState(true)
  const [viewLoading, setViewLoading] = useState(false)
  const [error, setError] = useState(null)
  const [searchText, setSearchText] = useState('')
  const [searchResults, setSearchResults] = useState(null)
  const [searching, setSearching] = useState(false)
  const [reindexOpen, setReindexOpen] = useState(false)
  const [reindexing, setReindexing] = useState(false)
  const [depth, setDepth] = useState(2)

  const onChangedRef = useRef(onNotebookChanged)
  useEffect(() => {
    onChangedRef.current = onNotebookChanged
  }, [onNotebookChanged])

  const lastStatusRef = useRef(notebook.graphStatus)

  const load = useCallback(
    async ({ silent = false } = {}) => {
      if (!silent) {
        setLoading(true)
      }
      setError(null)
      try {
        const data = await graphApi.overview(notebook.id)
        setGraph(data)
        if (!silent) {
          setView(overviewView(data))
          setSelectedId(null)
        }
        if (data.status !== lastStatusRef.current) {
          lastStatusRef.current = data.status
          if (data.status === 'INDEXED' || data.status === 'FAILED') {
            onChangedRef.current?.()
          }
        }
      } catch (caught) {
        if (!silent) {
          setError(toApiFailure(caught, 'Chargement du graphe impossible.'))
        }
      } finally {
        if (!silent) {
          setLoading(false)
        }
      }
    },
    [notebook.id],
  )

  useEffect(() => {
    load()
  }, [load])

  const indexing = graph?.status === 'INDEXING' || notebook.graphStatus === 'INDEXING'
  useInterval(() => load({ silent: true }), 2000, indexing)

  useEffect(() => {
    if (graph && view.kind === 'overview' && !containsNode(graph.nodes, selectedId)) {
      setSelectedId(null)
    }
  }, [graph, selectedId, view.kind])

  const selectedNode = useMemo(
    () => view.nodes.find((node) => node.id === selectedId) || null,
    [view.nodes, selectedId],
  )

  const handleSearch = async (event) => {
    event.preventDefault()
    const query = searchText.trim()
    if (!query) {
      setSearchResults(null)
      return
    }
    setSearching(true)
    setError(null)
    try {
      const result = await graphApi.search(notebook.id, query)
      setSearchResults(result.nodes || [])
    } catch (caught) {
      setError(toApiFailure(caught, 'Recherche dans le graphe impossible.'))
    } finally {
      setSearching(false)
    }
  }

  const openNeighborhood = async (entityId, requestedDepth = depth) => {
    setViewLoading(true)
    setError(null)
    try {
      const result = await graphApi.neighborhood(notebook.id, entityId, requestedDepth)
      setView({
        kind: 'neighborhood',
        nodes: result.nodes || [],
        edges: result.edges || [],
        truncated: Boolean(result.truncated),
        centerId: result.entityId,
        depth: result.depth,
      })
      setSelectedId(result.entityId)
      setDepth(requestedDepth)
    } catch (caught) {
      setError(toApiFailure(caught, 'Exploration du voisinage impossible.'))
    } finally {
      setViewLoading(false)
    }
  }

  const selectSearchResult = (node) => {
    setSelectedId(node.id)
    openNeighborhood(node.id)
  }

  const backToOverview = () => {
    setView(overviewView(graph))
    setSelectedId(null)
  }

  const handleReindex = async () => {
    setReindexing(true)
    setError(null)
    try {
      const updated = await graphApi.reindex(notebook.id)
      setGraph(updated)
      setView(overviewView(updated))
      setSelectedId(null)
      setSearchResults(null)
      lastStatusRef.current = updated.status
      setReindexOpen(false)
      onChangedRef.current?.()
    } catch (caught) {
      setError(toApiFailure(caught, 'Reindexation du graphe impossible.'))
      setReindexOpen(false)
    } finally {
      setReindexing(false)
    }
  }

  if (loading && !graph) {
    return <PageLoader label="Chargement du graphe…" />
  }

  const status = graph?.status || notebook.graphStatus
  const nodeCount = graph?.nodeCount ?? view.nodes.length
  const edgeCount = graph?.edgeCount ?? view.edges.length
  const centerName = graph?.nodes?.find((node) => node.id === view.centerId)?.name

  return (
    <div className="panel graph-panel">
      <header className="panel-header">
        <div>
          <h2>Graphe de connaissances</h2>
          <p>
            {nodeCount} entite{nodeCount > 1 ? 's' : ''} · {edgeCount} relation
            {edgeCount > 1 ? 's' : ''}. Le graphe est reconstruit a partir des documents
            indexes.
          </p>
        </div>
        <div className="panel-header-actions">
          <Badge tone={statusTone(status)}>{graphStatusLabel(status)}</Badge>
          <button
            type="button"
            className="button ghost small"
            onClick={() => load()}
            disabled={loading || indexing}
          >
            Rafraichir
          </button>
          <button
            type="button"
            className="button small"
            onClick={() => setReindexOpen(true)}
            disabled={reindexing || indexing || graph?.enabled === false}
          >
            Reindexer le graphe
          </button>
        </div>
      </header>

      {error ? (
        <ErrorBanner
          title="Graphe de connaissances"
          message={error.message}
          violations={error.violations}
          traceId={error.traceId}
        />
      ) : null}

      {graph && graph.enabled === false ? (
        <div className="inline-note warning">
          Le graphe de connaissances est desactive par la configuration du serveur.
        </div>
      ) : null}

      {graph && graph.truncated ? (
        <div className="inline-note">
          La vue est tronquee : {graph.nodeCount} entites et {graph.edgeCount} relations
          existent, seules les premieres sont affichees. Utilisez la recherche pour cibler
          une entite.
        </div>
      ) : null}

      {indexing ? (
        <div className="graph-progress">
          <Spinner size="lg" />
          <div>
            <strong>Reconstruction du graphe en cours…</strong>
            <p>
              L’extraction des entites et des relations s’execute en arriere-plan. Cette page
              se rafraichit automatiquement.
            </p>
          </div>
        </div>
      ) : status === 'NOT_INDEXED' ? (
        <EmptyState
          icon="◈"
          title="Aucun graphe pour ce notebook"
          description="Importez des documents puis lancez la reindexation. Le graphe est un index reconstructible : il ne remplace jamais le texte source."
          action={
            <button
              type="button"
              className="button primary"
              onClick={() => setReindexOpen(true)}
              disabled={reindexing || graph?.enabled === false}
            >
              Construire le graphe
            </button>
          }
        />
      ) : status === 'FAILED' ? (
        <EmptyState
          icon="!"
          title="La construction du graphe a echoue"
          description="Verifiez la cle Gemini et les journaux du serveur, puis relancez la reindexation."
          action={
            <button
              type="button"
              className="button primary"
              onClick={() => setReindexOpen(true)}
              disabled={reindexing}
            >
              Relancer la reindexation
            </button>
          }
        />
      ) : (
        <>
          <form className="graph-search" onSubmit={handleSearch}>
            <label className="field">
              <span>Rechercher une entite</span>
              <div className="graph-search-row">
                <input
                  type="search"
                  value={searchText}
                  onChange={(event) => setSearchText(event.target.value)}
                  placeholder="TCP, protocole, latence…"
                  maxLength={120}
                />
                <button type="submit" className="button" disabled={searching}>
                  {searching ? 'Recherche…' : 'Rechercher'}
                </button>
              </div>
            </label>
          </form>

          {searchResults ? (
            searchResults.length === 0 ? (
              <div className="inline-note">
                Aucune entite ne correspond a « {searchText.trim()} ».
              </div>
            ) : (
              <ul className="graph-search-results">
                {searchResults.map((node) => (
                  <li key={node.id}>
                    <button type="button" onClick={() => selectSearchResult(node)}>
                      <strong>{node.name}</strong>
                      <span>
                        {node.type} · {node.chunkCount} chunks · {node.documentCount} documents
                      </span>
                    </button>
                  </li>
                ))}
              </ul>
            )
          ) : null}

          <div className="graph-workspace">
            <div className="graph-stage">
              {view.kind === 'neighborhood' ? (
                <div className="graph-stage-head">
                  <span>
                    Voisinage de{' '}
                    <strong>{centerName || selectedNode?.name || 'l’entite'}</strong> · profondeur{' '}
                    {view.depth || depth}
                  </span>
                  <button type="button" className="button ghost small" onClick={backToOverview}>
                    Vue d’ensemble
                  </button>
                </div>
              ) : null}

              {view.truncated ? (
                <div className="inline-note small">
                  Sous-graphe tronque par la limite de noeuds ou d’aretes.
                </div>
              ) : null}

              {viewLoading ? (
                <PageLoader label="Exploration du voisinage…" />
              ) : view.nodes.length === 0 ? (
                <EmptyState
                  icon="◇"
                  title="Graphe vide"
                  description="Aucune entite n’a ete extraite. Verifiez que les documents sont prets puis relancez la reindexation."
                  action={
                    <button
                      type="button"
                      className="button primary"
                      onClick={() => setReindexOpen(true)}
                      disabled={reindexing}
                    >
                      Relancer la reindexation
                    </button>
                  }
                />
              ) : (
                <GraphCanvas
                  nodes={view.nodes}
                  edges={view.edges}
                  selectedId={selectedId}
                  onSelect={setSelectedId}
                />
              )}
            </div>

            <aside className="graph-details" aria-label="Detail de l'entite">
              {selectedNode ? (
                <>
                  <div className="graph-details-head">
                    <h3>{selectedNode.name}</h3>
                    <Badge tone="neutral">{selectedNode.type}</Badge>
                  </div>
                  <p className="graph-details-description">
                    {selectedNode.description
                      ? selectedNode.description
                      : 'Aucune description fournie par l’extraction.'}
                  </p>

                  {selectedNode.aliases?.length > 0 ? (
                    <div className="graph-aliases">
                      <span>Alias</span>
                      <ul>
                        {selectedNode.aliases.map((alias) => (
                          <li key={alias}>{alias}</li>
                        ))}
                      </ul>
                    </div>
                  ) : null}

                  <dl className="graph-stats">
                    <div>
                      <dt>Passages</dt>
                      <dd>{selectedNode.chunkCount}</dd>
                    </div>
                    <div>
                      <dt>Documents</dt>
                      <dd>{selectedNode.documentCount}</dd>
                    </div>
                  </dl>

                  <label className="field compact">
                    <span>Profondeur d’exploration</span>
                    <select
                      value={depth}
                      onChange={(event) => setDepth(Number(event.target.value))}
                    >
                      {DEPTHS.map((value) => (
                        <option key={value} value={value}>
                          {value} saut{value > 1 ? 's' : ''}
                        </option>
                      ))}
                    </select>
                  </label>

                  <button
                    type="button"
                    className="button primary block"
                    onClick={() => openNeighborhood(selectedNode.id, depth)}
                    disabled={viewLoading}
                  >
                    Explorer le voisinage
                  </button>
                  {view.kind === 'neighborhood' ? (
                    <button
                      type="button"
                      className="button ghost block"
                      onClick={backToOverview}
                    >
                      Revenir a la vue d’ensemble
                    </button>
                  ) : null}
                </>
              ) : (
                <div className="graph-details-empty">
                  <p>
                    Selectionnez une entite dans le graphe ou lancez une recherche pour voir
                    sa description, ses alias et ses passages de preuve.
                  </p>
                </div>
              )}
            </aside>
          </div>
        </>
      )}

      <ConfirmDialog
        open={reindexOpen}
        title="Reconstruire le graphe ?"
        description="Le graphe entier sera supprime puis reconstruit a partir des chunks indexes. Les documents et les conversations ne sont pas modifies. L’operation consomme des appels Gemini."
        confirmLabel="Reconstruire"
        busy={reindexing}
        onConfirm={handleReindex}
        onCancel={() => setReindexOpen(false)}
      />
    </div>
  )
}

function containsNode(nodes, id) {
  if (!id) {
    return false
  }
  return (nodes || []).some((node) => node.id === id)
}
