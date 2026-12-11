import { describe, expect, it } from 'vitest'
import {
  documentStatusLabel,
  formatBytes,
  formatDuration,
  graphStatusLabel,
  messageStatusLabel,
  modeLabel,
  pageLabel,
  statusTone,
  truncate,
} from './format.js'

describe('formatBytes', () => {
  it('formate les octets et les unites binaires', () => {
    expect(formatBytes(512)).toBe('512 o')
    expect(formatBytes(1536)).toBe('1.5 Ko')
    expect(formatBytes(15 * 1024 * 1024)).toBe('15 Mo')
  })

  it('gere les valeurs absentes', () => {
    expect(formatBytes(null)).toBe('—')
    expect(formatBytes(undefined)).toBe('—')
    expect(formatBytes('abc')).toBe('—')
  })
})

describe('formatDuration', () => {
  it('choisit millisecondes ou secondes', () => {
    expect(formatDuration(42)).toBe('42 ms')
    expect(formatDuration(1500)).toBe('1.5 s')
  })

  it('refuse les durees invalides', () => {
    expect(formatDuration(-1)).toBe('—')
    expect(formatDuration('nope')).toBe('—')
  })
})

describe('pageLabel', () => {
  it('distingue DOCX et pages PDF', () => {
    expect(pageLabel(null, null)).toBe('DOCX')
    expect(pageLabel(2, 2)).toBe('p. 2')
    expect(pageLabel(1, 3)).toBe('p. 1-3')
  })
})

describe('labels', () => {
  it('traduit les modes et statuts', () => {
    expect(modeLabel('RAG')).toBe('RAG')
    expect(modeLabel('GRAPH_RAG')).toBe('GraphRAG')
    expect(modeLabel('HYBRID')).toBe('Hybride')
    expect(modeLabel('INCONNU')).toBe('INCONNU')
    expect(modeLabel(null)).toBe('RAG')

    expect(documentStatusLabel('READY')).toBe('Pret')
    expect(documentStatusLabel('REINDEX_REQUIRED')).toBe('A reindexer')
    expect(graphStatusLabel('NOT_INDEXED')).toBe('Graphe absent')
    expect(messageStatusLabel('GENERATING')).toBe('Redaction')
  })

  it('associe une tonalite aux etats', () => {
    expect(statusTone('READY')).toBe('success')
    expect(statusTone('INDEXED')).toBe('success')
    expect(statusTone('FAILED')).toBe('danger')
    expect(statusTone('PENDING')).toBe('progress')
    expect(statusTone('INCONNU')).toBe('neutral')
  })
})

describe('truncate', () => {
  it('tronque avec une ellipse', () => {
    expect(truncate('abcdef', 3)).toBe('abc…')
    expect(truncate('abc', 3)).toBe('abc')
    expect(truncate('')).toBe('')
  })
})
