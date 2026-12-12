import { describe, expect, it } from 'vitest'
import { citationIndex, splitCitationMarkers } from './citations.js'

describe('splitCitationMarkers', () => {
  it('splits a text into text and citation segments', () => {
    expect(
      splitCitationMarkers('The TCP protocol [S1] guarantees [S2] order.'),
    ).toEqual([
      { type: 'text', value: 'The TCP protocol ' },
      { type: 'citation', value: '[S1]', index: 1 },
      { type: 'text', value: ' guarantees ' },
      { type: 'citation', value: '[S2]', index: 2 },
      { type: 'text', value: ' order.' },
    ])
  })

  it('accepts a citation at the start of the text', () => {
    expect(splitCitationMarkers('[S3] Sourced answer.')).toEqual([
      { type: 'citation', value: '[S3]', index: 3 },
      { type: 'text', value: ' Sourced answer.' },
    ])
  })

  it('leaves marker-free text intact', () => {
    expect(splitCitationMarkers('No source here.')).toEqual([
      { type: 'text', value: 'No source here.' },
    ])
  })

  it('ignores markers in the wrong format', () => {
    expect(splitCitationMarkers('See [s1] or [S-2] or (S1).')).toEqual([
      { type: 'text', value: 'See [s1] or [S-2] or (S1).' },
    ])
  })

  it('returns an empty array for empty text', () => {
    expect(splitCitationMarkers('')).toEqual([])
    expect(splitCitationMarkers(null)).toEqual([])
  })
})

describe('citationIndex', () => {
  it('extracts a valid index', () => {
    expect(citationIndex('[S12]')).toBe(12)
  })

  it('rejects invalid formats', () => {
    expect(citationIndex('S1')).toBeNull()
    expect(citationIndex('[s1]')).toBeNull()
    expect(citationIndex(null)).toBeNull()
  })
})
