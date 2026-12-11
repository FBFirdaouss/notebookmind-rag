import { useCallback, useEffect, useMemo, useState } from 'react'
import { Link, useNavigate, useParams, useSearchParams } from 'react-router-dom'
import { notebooksApi } from '../api/notebooks.js'
import { isApiError } from '../api/client.js'
import Badge from '../components/ui/Badge.jsx'
import ConfirmDialog from '../components/ui/ConfirmDialog.jsx'
import EmptyState from '../components/ui/EmptyState.jsx'
import ErrorBanner from '../components/ui/ErrorBanner.jsx'
import Tabs from '../components/ui/Tabs.jsx'
import { PageLoader } from '../components/ui/Spinner.jsx'
import NotebookFormModal from '../components/notebooks/NotebookFormModal.jsx'
import DocumentsPanel from '../components/documents/DocumentsPanel.jsx'
import ChatPanel from '../components/chat/ChatPanel.jsx'
import GraphPanel from '../components/graph/GraphPanel.jsx'
import ComparePanel from '../components/compare/ComparePanel.jsx'
import {
  formatRelative,
  graphStatusLabel,
  statusTone,
} from '../utils/format.js'

const TAB_IDS = ['documents', 'chat', 'graph', 'compare']

export default function NotebookPage() {
  const { notebookId } = useParams()
  const navigate = useNavigate()
  const [searchParams, setSearchParams] = useSearchParams()
  const [notebook, setNotebook] = useState(null)
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState(null)
  const [notFound, setNotFound] = useState(false)
  const [editing, setEditing] = useState(false)
  const [saving, setSaving] = useState(false)
  const [formError, setFormError] = useState(null)
  const [deleteOpen, setDeleteOpen] = useState(false)
  const [deleting, setDeleting] = useState(false)

  const tabParam = searchParams.get('tab')
  const activeTab = TAB_IDS.includes(tabParam) ? tabParam : 'documents'

  const load = useCallback(
    async ({ silent = false } = {}) => {
      if (!silent) {
        setLoading(true)
        setError(null)
      }
      try {
        const data = await notebooksApi.get(notebookId)
        let stats = null
        try {
          stats = await notebooksApi.stats(notebookId)
        } catch {
          stats = null
        }
        setNotebook(stats ? { ...data, ...stats } : data)
        setNotFound(false)
      } catch (caught) {
        if (isApiError(caught) && caught.status === 404) {
          setNotebook(null)
          setNotFound(true)
        } else if (!silent) {
          setError(
            isApiError(caught)
              ? caught
              : { message: 'Chargement du notebook impossible.' },
          )
        }
      } finally {
        if (!silent) {
          setLoading(false)
        }
      }
    },
    [notebookId],
  )

  useEffect(() => {
    load()
  }, [load])

  const refreshNotebook = useCallback(() => load({ silent: true }), [load])

  const setTab = (tabId) => {
    const next = new URLSearchParams(searchParams)
    if (tabId === 'documents') {
      next.delete('tab')
    } else {
      next.set('tab', tabId)
    }
    setSearchParams(next, { replace: true })
  }

  const tabs = useMemo(() => {
    if (!notebook) {
      return []
    }
    return [
      {
        id: 'documents',
        label: 'Documents',
        badge: `${notebook.documentCount || 0}/${notebook.documentLimit || 4}`,
      },
      { id: 'chat', label: 'Chat' },
      { id: 'graph', label: 'Graphe' },
      { id: 'compare', label: 'Comparaison' },
    ]
  }, [notebook])

  const handleEdit = async (payload) => {
    setSaving(true)
    setFormError(null)
    try {
      const updated = await notebooksApi.update(notebook.id, payload)
      setNotebook((current) => ({ ...current, ...updated }))
      setEditing(false)
    } catch (caught) {
      setFormError(
        isApiError(caught)
          ? caught
          : { message: 'Enregistrement du notebook impossible.' },
      )
    } finally {
      setSaving(false)
    }
  }

  const handleDelete = async () => {
    setDeleting(true)
    setError(null)
    try {
      await notebooksApi.remove(notebook.id)
      navigate('/', { replace: true })
    } catch (caught) {
      setError(
        isApiError(caught)
          ? caught
          : { message: 'Suppression du notebook impossible.' },
      )
      setDeleteOpen(false)
    } finally {
      setDeleting(false)
    }
  }

  if (loading && !notebook) {
    return <PageLoader label="Ouverture du notebook…" />
  }

  if (notFound) {
    return (
      <div className="page">
        <EmptyState
          icon="∅"
          title="Notebook introuvable"
          description="Ce notebook n’existe pas ou appartient a un autre compte. Aucun contenu n’est partage entre utilisateurs."
          action={
            <Link className="button primary" to="/">
              Revenir a mes notebooks
            </Link>
          }
        />
      </div>
    )
  }

  if (!notebook) {
    return (
      <div className="page">
        {error ? (
          <ErrorBanner
            title="Chargement impossible"
            message={error.message}
            traceId={error.traceId}
          >
            <button type="button" className="button small" onClick={() => load()}>
              Reessayer
            </button>
          </ErrorBanner>
        ) : null}
      </div>
    )
  }

  return (
    <div className="page notebook-page">
      <nav className="breadcrumb" aria-label="Fil d’Ariane">
        <Link to="/">Mes notebooks</Link>
        <span aria-hidden="true">/</span>
        <span>{notebook.title}</span>
      </nav>

      <header className="notebook-header">
        <div className="notebook-heading">
          <h1>{notebook.title}</h1>
          {notebook.description ? <p>{notebook.description}</p> : null}
          <div className="notebook-meta">
            <Badge tone={statusTone(notebook.graphStatus)}>
              {graphStatusLabel(notebook.graphStatus)}
            </Badge>
            <span>
              {notebook.documentCount || 0} / {notebook.documentLimit || 4} documents
            </span>
            <span>Modifie {formatRelative(notebook.updatedAt)}</span>
          </div>
        </div>
        <div className="notebook-actions">
          <button
            type="button"
            className="button ghost small"
            onClick={() => {
              setFormError(null)
              setEditing(true)
            }}
          >
            Modifier
          </button>
          <button
            type="button"
            className="button ghost small danger-text"
            onClick={() => setDeleteOpen(true)}
          >
            Supprimer
          </button>
        </div>
      </header>

      {error ? (
        <ErrorBanner
          title="Notebook"
          message={error.message}
          violations={error.violations}
          traceId={error.traceId}
        >
          <button type="button" className="button small" onClick={refreshNotebook}>
            Rafraichir
          </button>
        </ErrorBanner>
      ) : null}

      <Tabs tabs={tabs} value={activeTab} onChange={setTab} ariaLabel="Sections du notebook" />

      <div className="tab-panel">
        {activeTab === 'documents' ? (
          <DocumentsPanel notebook={notebook} onNotebookChanged={refreshNotebook} />
        ) : null}
        {activeTab === 'chat' ? <ChatPanel notebook={notebook} /> : null}
        {activeTab === 'graph' ? (
          <GraphPanel notebook={notebook} onNotebookChanged={refreshNotebook} />
        ) : null}
        {activeTab === 'compare' ? <ComparePanel notebook={notebook} /> : null}
      </div>

      <NotebookFormModal
        open={editing}
        mode="edit"
        initial={notebook}
        busy={saving}
        error={formError}
        onSubmit={handleEdit}
        onClose={() => setEditing(false)}
      />

      <ConfirmDialog
        open={deleteOpen}
        title="Supprimer ce notebook ?"
        description={`« ${notebook.title} » et tout son contenu (documents, fichiers, conversations et graphe) seront definitivement supprimes.`}
        confirmLabel="Supprimer"
        busy={deleting}
        onConfirm={handleDelete}
        onCancel={() => setDeleteOpen(false)}
      />
    </div>
  )
}
