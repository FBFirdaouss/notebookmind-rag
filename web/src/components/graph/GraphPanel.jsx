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
          setError(toApiFailure(caught, 'Could not load the graph.'))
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
      setError(toApiFailure(caught, 'Graph search failed.'))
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
      setError(toApiFailure(caught, 'Could not explore the neighborhood.'))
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
      setError(toApiFailure(caught, 'Graph reindexing failed.'))
      setReindexOpen(false)
    } finally {
      setReindexing(false)
    }
  }

  if (loading && !graph) {
    return <PageLoader label="Loading the graph…" />
  }

  const status = graph?.status || notebook.graphStatus
  const nodeCount = graph?.nodeCount ?? view.nodes.length
  const edgeCount = graph?.edgeCount ?? view.edges.length
  const centerName = graph?.nodes?.find((node) => node.id === view.centerId)?.name

  return (
    <div className="panel graph-panel">
      <header className="panel-header">
        <div>
          <h2>Knowledge graph</h2>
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
            Refresh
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
          title="Knowledge graph"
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
          The view is truncated: {graph.nodeCount} entities and {graph.edgeCount} relations
          exist, only the first ones are shown. Use search to target an entity.
        </div>
      ) : null}

      {indexing ? (
        <div className="graph-progress">
          <Spinner size="lg" />
          <div>
            <strong>Rebuilding the graph…</strong>
            <p>
              Entity and relation extraction runs in the background. This page
              refreshes automatically.
            </p>
          </div>
        </div>
      ) : status === 'NOT_INDEXED' ? (
        <EmptyState
          icon="◈"
          title="No graph for this notebook"
          description="Import documents then start the indexing. The graph is a rebuildable index: it never replaces the source text."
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
          title="Graph construction failed"
          description="Check the Gemini key and server logs, then restart the indexing."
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
              <span>Search an entity</span>
              <div className="graph-search-row">
                <input
                  type="search"
                  value={searchText}
                  onChange={(event) => setSearchText(event.target.value)}
                  placeholder="TCP, protocole, latence…"
                  maxLength={120}
                />
                <button type="submit" className="button" disabled={searching}>
                  {searching ? 'Searching…' : 'Search'}
                </button>
              </div>
            </label>
          </form>

          {searchResults ? (
            searchResults.length === 0 ? (
              <div className="inline-note">
                No entity matches “{searchText.trim()}”.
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
                    Neighborhood of{' '}
                    <strong>{centerName || selectedNode?.name || 'the entity'}</strong> · depth{' '}
                    {view.depth || depth}
                  </span>
                  <button type="button" className="button ghost small" onClick={backToOverview}>
                    Overview
                  </button>
                </div>
              ) : null}

              {view.truncated ? (
                <div className="inline-note small">
                  Subgraph truncated by the node or edge limit.
                </div>
              ) : null}

              {viewLoading ? (
                <PageLoader label="Exploring neighborhood…" />
              ) : view.nodes.length === 0 ? (
                <EmptyState
                  icon="◇"
                  title="Empty graph"
                  description="No entities were extracted. Check that the documents are ready, then restart the indexing."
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

            <aside className="graph-details" aria-label="Entity details">
              {selectedNode ? (
                <>
                  <div className="graph-details-head">
                    <h3>{selectedNode.name}</h3>
                    <Badge tone="neutral">{selectedNode.type}</Badge>
                  </div>
                  <p className="graph-details-description">
                    {selectedNode.description
                      ? selectedNode.description
                      : 'No description provided by the extraction.'}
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
                    <span>Exploration depth</span>
                    <select
                      value={depth}
                      onChange={(event) => setDepth(Number(event.target.value))}
                    >
                      {DEPTHS.map((value) => (
                        <option key={value} value={value}>
                          {value} hop{value > 1 ? 's' : ''}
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
                    Explore neighborhood
                  </button>
                  {view.kind === 'neighborhood' ? (
                    <button
                      type="button"
                      className="button ghost block"
                      onClick={backToOverview}
                    >
                      Back to overview
                    </button>
                  ) : null}
                </>
              ) : (
                <div className="graph-details-empty">
                  <p>
                    Select an entity in the graph or run a search to see
                    its description, aliases and evidence passages.
                  </p>
                </div>
              )}
            </aside>
          </div>
        </>
      )}

      <ConfirmDialog
        open={reindexOpen}
        title="Rebuild the graph?"
        description="The entire graph will be deleted and rebuilt from the indexed chunks. Documents and conversations are not modified. This operation consumes Gemini calls."
        confirmLabel="Rebuild"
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
