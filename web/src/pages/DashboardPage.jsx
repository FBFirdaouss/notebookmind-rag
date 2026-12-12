import { useCallback, useEffect, useMemo, useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { notebooksApi } from '../api/notebooks.js'
import { isApiError } from '../api/client.js'
import { useAuth } from '../auth/AuthContext.jsx'
import EmptyState from '../components/ui/EmptyState.jsx'
import ErrorBanner from '../components/ui/ErrorBanner.jsx'
import { PageLoader } from '../components/ui/Spinner.jsx'
import ConfirmDialog from '../components/ui/ConfirmDialog.jsx'
import NotebookCard from '../components/notebooks/NotebookCard.jsx'
import NotebookFormModal from '../components/notebooks/NotebookFormModal.jsx'

export default function DashboardPage() {
  const { user } = useAuth()
  const navigate = useNavigate()
  const [notebooks, setNotebooks] = useState([])
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState(null)
  const [formState, setFormState] = useState(null)
  const [formError, setFormError] = useState(null)
  const [saving, setSaving] = useState(false)
  const [pendingDelete, setPendingDelete] = useState(null)
  const [deleting, setDeleting] = useState(false)

  const load = useCallback(async () => {
    setError(null)
    setLoading(true)
    try {
      const page = await notebooksApi.list({ page: 0, size: 50 })
      setNotebooks(page.content || [])
    } catch (caught) {
      setError(caught)
    } finally {
      setLoading(false)
    }
  }, [])

  useEffect(() => {
    load()
  }, [load])

  const summary = useMemo(() => {
    const documents = notebooks.reduce(
      (total, notebook) => total + (notebook.documentCount || 0),
      0,
    )
    const remaining = notebooks.reduce(
      (total, notebook) =>
        total + Math.max(0, (notebook.documentLimit || 4) - (notebook.documentCount || 0)),
      0,
    )
    const totalSlots = notebooks.reduce(
      (total, notebook) => total + (notebook.documentLimit || 4),
      0,
    )
    const graphsReady = notebooks.filter(
      (notebook) => notebook.graphStatus === 'INDEXED',
    ).length
    return { documents, remaining, totalSlots, graphsReady }
  }, [notebooks])

  const openCreate = () => {
    setFormError(null)
    setFormState({ mode: 'create', notebook: null })
  }

  const openEdit = (notebook) => {
    setFormError(null)
    setFormState({ mode: 'edit', notebook })
  }

  const handleSave = async (payload) => {
    if (!formState) {
      return
    }
    setSaving(true)
    setFormError(null)
    try {
      if (formState.mode === 'edit') {
        const updated = await notebooksApi.update(formState.notebook.id, payload)
        setNotebooks((current) =>
          current.map((notebook) => (notebook.id === updated.id ? updated : notebook)),
        )
        setFormState(null)
      } else {
        const created = await notebooksApi.create(payload)
        setFormState(null)
        navigate(`/notebooks/${created.id}`)
      }
    } catch (caught) {
      setFormError(isApiError(caught) ? caught : { message: 'Could not save.' })
    } finally {
      setSaving(false)
    }
  }

  const handleDelete = async () => {
    if (!pendingDelete) {
      return
    }
    setDeleting(true)
    try {
      await notebooksApi.remove(pendingDelete.id)
      setNotebooks((current) =>
        current.filter((notebook) => notebook.id !== pendingDelete.id),
      )
      setPendingDelete(null)
    } catch (caught) {
      setError(caught)
    } finally {
      setDeleting(false)
    }
  }

  if (loading && notebooks.length === 0) {
    return <PageLoader label="Loading your notebooks…" />
  }

  return (
    <div className="page dashboard-page">
      <header className="page-header">
        <div>
          <p className="eyebrow">Workspace</p>
          <h1>Hello {user?.displayName?.split(' ')[0] || ''}</h1>
          <p className="page-subtitle">
            Your courses, documents and conversations in one place.
          </p>
        </div>
        <button type="button" className="button primary" onClick={openCreate}>
          + New notebook
        </button>
      </header>

      {error ? (
        <ErrorBanner
          title="Could not load"
          message={error.message}
          traceId={error.traceId}
        >
          <button type="button" className="button small" onClick={load}>
            Reessayer
          </button>
        </ErrorBanner>
      ) : null}

      <section className="summary-grid" aria-label="Summary">
        <div className="summary-card">
          <span className="summary-label">Notebooks</span>
          <strong>{notebooks.length}</strong>
          <small>workspaces</small>
        </div>
        <div className="summary-card">
          <span className="summary-label">Imported documents</span>
          <strong>{summary.documents}</strong>
          <small>PDF and DOCX</small>
        </div>
        <div className="summary-card">
          <span className="summary-label">Remaining slots</span>
          <strong>{summary.remaining}</strong>
          <small>of {summary.totalSlots} in total</small>
        </div>
        <div className="summary-card">
          <span className="summary-label">Graphs ready</span>
          <strong>{summary.graphsReady}</strong>
          <small>exploration available</small>
        </div>
      </section>

      {notebooks.length === 0 ? (
        <EmptyState
          icon="▤"
          title="No notebooks yet"
          description="Create a notebook, import up to four PDF or DOCX documents, then ask them questions."
          action={
            <button type="button" className="button primary" onClick={openCreate}>
              Creer mon premier notebook
            </button>
          }
        />
      ) : (
        <section className="notebook-grid" aria-label="Notebooks">
          {notebooks.map((notebook) => (
            <NotebookCard
              key={notebook.id}
              notebook={notebook}
              onEdit={openEdit}
              onDelete={setPendingDelete}
            />
          ))}
        </section>
      )}

      <NotebookFormModal
        open={Boolean(formState)}
        mode={formState?.mode}
        initial={formState?.notebook}
        busy={saving}
        error={formError}
        onSubmit={handleSave}
        onClose={() => setFormState(null)}
      />

      <ConfirmDialog
        open={Boolean(pendingDelete)}
        title="Delete this notebook?"
        description={
          pendingDelete
            ? `“${pendingDelete.title}” and all its content (documents, files, conversations and graph) will be permanently deleted.`
            : ''
        }
        confirmLabel="Delete"
        busy={deleting}
        onConfirm={handleDelete}
        onCancel={() => setPendingDelete(null)}
      />
    </div>
  )
}
