import { useCallback, useEffect, useRef, useState } from 'react'
import { documentsApi } from '../../api/documents.js'
import { isApiError } from '../../api/client.js'
import { useInterval } from '../../hooks/useInterval.js'
import Badge from '../ui/Badge.jsx'
import ConfirmDialog from '../ui/ConfirmDialog.jsx'
import EmptyState from '../ui/EmptyState.jsx'
import ErrorBanner from '../ui/ErrorBanner.jsx'
import { PageLoader } from '../ui/Spinner.jsx'
import DocumentRow from './DocumentRow.jsx'

const ACCEPTED_EXTENSIONS = ['.pdf', '.docx']
const MAX_BYTES = 15 * 1024 * 1024
const PROCESSING_STATUSES = new Set([
  'UPLOADED',
  'VALIDATING',
  'EXTRACTING',
  'CHUNKING',
  'CHUNKED',
  'EMBEDDING',
  'INDEXING_VECTORS',
  'EXTRACTING_GRAPH',
])

function hasProcessing(documents) {
  return documents.some((document) => PROCESSING_STATUSES.has(document.status))
}

export default function DocumentsPanel({ notebook, onNotebookChanged }) {
  const [documents, setDocuments] = useState([])
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState(null)
  const [uploadError, setUploadError] = useState(null)
  const [uploading, setUploading] = useState(false)
  const [busyId, setBusyId] = useState(null)
  const [pendingDelete, setPendingDelete] = useState(null)
  const [deleting, setDeleting] = useState(false)
  const [dragging, setDragging] = useState(false)
  const inputRef = useRef(null)
  const hadProcessing = useRef(false)

  const load = useCallback(
    async ({ silent = false } = {}) => {
      if (!silent) {
        setLoading(true)
      }
      setError(null)
      try {
        const result = await documentsApi.list(notebook.id)
        setDocuments(result || [])
        const stillProcessing = hasProcessing(result || [])
        if (hadProcessing.current && !stillProcessing) {
          onNotebookChanged?.()
        }
        hadProcessing.current = stillProcessing
        return result || []
      } catch (caught) {
        setError(caught)
        return []
      } finally {
        if (!silent) {
          setLoading(false)
        }
      }
    },
    [notebook.id, onNotebookChanged],
  )

  useEffect(() => {
    load()
  }, [load])

  useInterval(
    () => load({ silent: true }),
    1500,
    hasProcessing(documents),
  )

  const quotaFull = (notebook.documentCount || 0) >= (notebook.documentLimit || 4)

  const handleFiles = async (fileList) => {
    setUploadError(null)
    const file = fileList?.[0]
    if (!file) {
      return
    }
    const extension = file.name.slice(file.name.lastIndexOf('.')).toLowerCase()
    if (!ACCEPTED_EXTENSIONS.includes(extension)) {
      setUploadError('Only PDF and DOCX files are accepted.')
      return
    }
    if (file.size > MAX_BYTES) {
      setUploadError('The file exceeds the 15 MB limit.')
      return
    }
    if (quotaFull) {
      setUploadError('This notebook has reached its limit of 4 documents.')
      return
    }
    setUploading(true)
    try {
      await documentsApi.upload(notebook.id, file)
      await load({ silent: true })
      onNotebookChanged?.()
    } catch (caught) {
      setUploadError(
        isApiError(caught)
          ? caught
          : { message: 'Import failed. Please try again.' },
      )
    } finally {
      setUploading(false)
      if (inputRef.current) {
        inputRef.current.value = ''
      }
    }
  }

  const handleReindex = async (document) => {
    setBusyId(document.id)
    setError(null)
    try {
      const updated = await documentsApi.reindex(notebook.id, document.id)
      setDocuments((current) =>
        current.map((item) => (item.id === updated.id ? updated : item)),
      )
      hadProcessing.current = true
      onNotebookChanged?.()
    } catch (caught) {
      setError(caught)
    } finally {
      setBusyId(null)
    }
  }

  const handleDelete = async () => {
    if (!pendingDelete) {
      return
    }
    setDeleting(true)
    setError(null)
    try {
      await documentsApi.remove(notebook.id, pendingDelete.id)
      setDocuments((current) => current.filter((item) => item.id !== pendingDelete.id))
      setPendingDelete(null)
      onNotebookChanged?.()
    } catch (caught) {
      setError(caught)
    } finally {
      setDeleting(false)
    }
  }

  if (loading) {
    return <PageLoader label="Loading documents…" />
  }

  const userMessage = uploadError || error

  return (
    <div className="panel documents-panel">
      <header className="panel-header">
        <div>
          <h2>Documents</h2>
          <p>
            {notebook.documentCount || 0} of {notebook.documentLimit || 4} slots used.
            Files are extracted, chunked, then indexed.
          </p>
        </div>
        <button type="button" className="button ghost small" onClick={() => load()}>
          Refresh
        </button>
      </header>

      {userMessage ? (
        <ErrorBanner
          title="Import documentaire"
          message={userMessage.message}
          violations={userMessage.violations}
          traceId={userMessage.traceId}
        />
      ) : null}

      {quotaFull ? (
        <div className="inline-note warning">
          <Badge tone="warning">Quota reached</Badge>
          Delete a document to free a slot. The limit of 4 is enforced by the
          server.
        </div>
      ) : null}

      <div
        className={`dropzone ${dragging ? 'dragging' : ''} ${quotaFull ? 'disabled' : ''}`}
        onDragOver={(event) => {
          event.preventDefault()
          if (!quotaFull) {
            setDragging(true)
          }
        }}
        onDragLeave={() => setDragging(false)}
        onDrop={(event) => {
          event.preventDefault()
          setDragging(false)
          if (!quotaFull && !uploading) {
            handleFiles(event.dataTransfer.files)
          }
        }}
      >
        <input
          ref={inputRef}
          type="file"
          accept=".pdf,.docx,application/pdf,application/vnd.openxmlformats-officedocument.wordprocessingml.document"
          className="sr-only"
          onChange={(event) => handleFiles(event.target.files)}
          disabled={quotaFull || uploading}
        />
        <div className="dropzone-icon" aria-hidden="true">
          ⇪
        </div>
        <div>
          <strong>
            {uploading ? 'Importing…' : 'Drop a PDF or DOCX here'}
          </strong>
          <p>15 MB maximum. The real type is verified by the server.</p>
        </div>
        <button
          type="button"
          className="button"
          onClick={() => inputRef.current?.click()}
          disabled={quotaFull || uploading}
        >
          Choose a file
        </button>
      </div>

      {documents.length === 0 ? (
        <EmptyState
          icon="▥"
          title="No documents"
          description="Import a course file to start extraction, embeddings and Chroma indexing."
        />
      ) : (
        <ul className="document-list">
          {documents.map((document) => (
            <DocumentRow
              key={document.id}
              document={document}
              busy={busyId === document.id}
              onReindex={handleReindex}
              onDelete={setPendingDelete}
            />
          ))}
        </ul>
      )}

      <ConfirmDialog
        open={Boolean(pendingDelete)}
        title="Delete this document?"
        description={
          pendingDelete
            ? `“${pendingDelete.filename}” will be deleted with its chunks, vectors and graph evidence.`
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
