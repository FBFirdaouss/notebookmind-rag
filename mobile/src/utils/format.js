const dateFormatter = new Intl.DateTimeFormat('fr-FR', {
  dateStyle: 'medium',
  timeStyle: 'short',
})

const shortDateFormatter = new Intl.DateTimeFormat('fr-FR', {
  dateStyle: 'medium',
})

function formatDateTime(value) {
  if (!value) return '—'
  const date = new Date(value)
  return Number.isNaN(date.getTime()) ? '—' : dateFormatter.format(date)
}

function formatDate(value) {
  if (!value) return '—'
  const date = new Date(value)
  return Number.isNaN(date.getTime()) ? '—' : shortDateFormatter.format(date)
}

function formatRelative(value) {
  if (!value) return '—'
  const date = new Date(value)
  if (Number.isNaN(date.getTime())) return '—'
  const seconds = Math.round((date.getTime() - Date.now()) / 1000)
  const formatter = new Intl.RelativeTimeFormat('fr-FR', { numeric: 'auto' })
  const thresholds = [
    ['year', 60 * 60 * 24 * 365],
    ['month', 60 * 60 * 24 * 30],
    ['week', 60 * 60 * 24 * 7],
    ['day', 60 * 60 * 24],
    ['hour', 60 * 60],
    ['minute', 60],
  ]
  for (const [unit, secondsPerUnit] of thresholds) {
    if (Math.abs(seconds) >= secondsPerUnit) {
      return formatter.format(Math.round(seconds / secondsPerUnit), unit)
    }
  }
  return 'a l’instant'
}

function formatBytes(bytes) {
  if (bytes === null || bytes === undefined || Number.isNaN(Number(bytes))) {
    return '—'
  }
  const value = Number(bytes)
  if (value < 1024) return `${value} o`
  const units = ['Ko', 'Mo', 'Go']
  let amount = value
  let unitIndex = -1
  do {
    amount /= 1024
    unitIndex += 1
  } while (amount >= 1024 && unitIndex < units.length - 1)
  return `${amount.toFixed(amount >= 10 ? 0 : 1)} ${units[unitIndex]}`
}

function formatDuration(milliseconds) {
  const value = Number(milliseconds)
  if (!Number.isFinite(value) || value < 0) return '—'
  return value < 1000 ? `${Math.round(value)} ms` : `${(value / 1000).toFixed(1)} s`
}

function pageLabel(pageStart, pageEnd) {
  if (pageStart === null || pageStart === undefined) return 'DOCX'
  if (pageEnd === null || pageEnd === undefined || pageEnd === pageStart) {
    return `p. ${pageStart}`
  }
  return `p. ${pageStart}-${pageEnd}`
}

function truncate(text, maxLength = 160) {
  if (!text) return ''
  return text.length <= maxLength ? text : `${text.slice(0, maxLength).trimEnd()}…`
}

const DOCUMENT_STATUS_LABELS = {
  UPLOADED: 'Recu',
  VALIDATING: 'Validation',
  EXTRACTING: 'Extraction',
  CHUNKING: 'Decoupage',
  CHUNKED: 'Decoupe',
  EMBEDDING: 'Embeddings',
  INDEXING_VECTORS: 'Indexation',
  EXTRACTING_GRAPH: 'Graphe',
  READY: 'Pret',
  FAILED: 'Echec',
  REINDEX_REQUIRED: 'A reindexer',
}

function documentStatusLabel(status) {
  return DOCUMENT_STATUS_LABELS[status] || status || 'Inconnu'
}

function statusTone(status) {
  switch (status) {
    case 'READY':
    case 'INDEXED':
    case 'COMPLETED':
      return 'success'
    case 'FAILED':
      return 'danger'
    case 'REINDEX_REQUIRED':
    case 'NOT_INDEXED':
      return 'warning'
    case 'UPLOADED':
    case 'VALIDATING':
    case 'EXTRACTING':
    case 'CHUNKING':
    case 'CHUNKED':
    case 'EMBEDDING':
    case 'INDEXING_VECTORS':
    case 'EXTRACTING_GRAPH':
    case 'INDEXING':
    case 'PENDING':
    case 'RETRIEVING':
    case 'GENERATING':
      return 'progress'
    default:
      return 'neutral'
  }
}

const GRAPH_STATUS_LABELS = {
  NOT_INDEXED: 'Graphe absent',
  INDEXING: 'Indexation…',
  INDEXED: 'Graphe pret',
  FAILED: 'Graphe en echec',
}

function graphStatusLabel(status) {
  return GRAPH_STATUS_LABELS[status] || status || 'Inconnu'
}

const MODE_LABELS = {
  RAG: 'RAG',
  GRAPH_RAG: 'GraphRAG',
  HYBRID: 'Hybride',
}

function modeLabel(mode) {
  return MODE_LABELS[mode] || mode || 'RAG'
}

const MESSAGE_STATUS_LABELS = {
  PENDING: 'En attente',
  RETRIEVING: 'Recherche des sources',
  GENERATING: 'Redaction',
  COMPLETED: 'Termine',
  FAILED: 'Echec',
}

function messageStatusLabel(status) {
  return MESSAGE_STATUS_LABELS[status] || status || 'Inconnu'
}

function pluralize(count, singular, plural = `${singular}s`) {
  return count > 1 ? plural : singular
}

module.exports = {
  formatDateTime,
  formatDate,
  formatRelative,
  formatBytes,
  formatDuration,
  pageLabel,
  truncate,
  documentStatusLabel,
  statusTone,
  graphStatusLabel,
  modeLabel,
  messageStatusLabel,
  pluralize,
}
