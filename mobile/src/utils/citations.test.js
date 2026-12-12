const { splitCitationMarkers, citationIndex } = require('./citations')

describe('splitCitationMarkers', () => {
  it('decoupe un texte en segments texte et citations', () => {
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

  it('accepte une citation en debut de texte', () => {
    expect(splitCitationMarkers('[S3] Sourced answer.')).toEqual([
      { type: 'citation', value: '[S3]', index: 3 },
      { type: 'text', value: ' Sourced answer.' },
    ])
  })

  it('laisse le texte sans marqueur intact', () => {
    expect(splitCitationMarkers('No source here.')).toEqual([
      { type: 'text', value: 'No source here.' },
    ])
  })

  it('ignore les marqueurs hors format', () => {
    expect(splitCitationMarkers('See [s1] or [S-2] or (S1).')).toEqual([
      { type: 'text', value: 'See [s1] or [S-2] or (S1).' },
    ])
  })

  it('retourne un tableau vide pour un texte vide', () => {
    expect(splitCitationMarkers('')).toEqual([])
    expect(splitCitationMarkers(null)).toEqual([])
  })
})

describe('citationIndex', () => {
  it('extrait un index valide et refuse les formats invalides', () => {
    expect(citationIndex('[S12]')).toBe(12)
    expect(citationIndex('S1')).toBeNull()
    expect(citationIndex('[s1]')).toBeNull()
    expect(citationIndex(null)).toBeNull()
  })
})
