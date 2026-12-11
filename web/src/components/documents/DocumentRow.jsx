import Badge from '../ui/Badge.jsx'
import Spinner from '../ui/Spinner.jsx'
import {
  documentStatusLabel,
  formatBytes,
  formatRelative,
  pageLabel,
  statusTone,
} from '../../utils/format.js'

function fileGlyph(mimeType) {
  if (mimeType?.includes('pdf')) {
    return 'PDF'
  }
  if (mimeType?.includes('word') || mimeType?.includes('document')) {
    return 'DOCX'
  }
  return 'DOC'
}

export default function DocumentRow({ document, busy, onReindex, onDelete }) {
  const processing = document.status === 'READY' ? false : isProcessing(document.status)
  const canReindex =
    !processing && ['READY', 'FAILED', 'REINDEX_REQUIRED', 'CHUNKED'].includes(document.status)
  const canDelete = !processing

  return (
    <li className="document-row">
      <div className={`file-glyph file-${fileGlyph(document.mimeType).toLowerCase()}`}>
        {fileGlyph(document.mimeType)}
      </div>

      <div className="document-main">
        <div className="document-title">
          <strong title={document.filename}>{document.filename}</strong>
          <Badge tone={statusTone(document.status)}>
            {processing ? <Spinner size="xs" label="Traitement" /> : null}
            {documentStatusLabel(document.status)}
          </Badge>
        </div>
        <div className="document-meta">
          <span>{formatBytes(document.sizeBytes)}</span>
          <span>{document.pageCount > 0 ? pageLabel(document.pageCount, document.pageCount) : 'DOCX'}</span>
          <span>{document.chunkCount} chunks</span>
          <span>MAJ {formatRelative(document.updatedAt)}</span>
        </div>
        {document.status === 'FAILED' && (document.errorMessage || document.errorCode) ? (
          <p className="document-error">
            <code>{document.errorCode || 'INGESTION_FAILED'}</code>{' '}
            {document.errorMessage || 'Le traitement a echoue.'}
          </p>
        ) : null}
      </div>

      <div className="document-actions">
        {canReindex ? (
          <button
            type="button"
            className="button ghost small"
            onClick={() => onReindex(document)}
            disabled={busy}
          >
            Reindexer
          </button>
        ) : null}
        <button
          type="button"
          className="button ghost small danger-text"
          onClick={() => onDelete(document)}
          disabled={!canDelete || busy}
          title={!canDelete ? 'Attendez la fin du traitement.' : undefined}
        >
          Supprimer
        </button>
      </div>
    </li>
  )
}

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

function isProcessing(status) {
  return PROCESSING_STATUSES.has(status)
}
