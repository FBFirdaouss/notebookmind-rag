import { describe, expect, it } from 'vitest'
import { citationIndex, splitCitationMarkers } from './citations.js'

describe('splitCitationMarkers', () => {
  it('decoupe un texte en segments texte et citations', () => {
    expect(
      splitCitationMarkers('Le protocole TCP [S1] garantit [S2] l’ordre.'),
    ).toEqual([
      { type: 'text', value: 'Le protocole TCP ' },
      { type: 'citation', value: '[S1]', index: 1 },
      { type: 'text', value: ' garantit ' },
      { type: 'citation', value: '[S2]', index: 2 },
      { type: 'text', value: ' l’ordre.' },
    ])
  })

  it('accepte une citation en debut de texte', () => {
    expect(splitCitationMarkers('[S3] Reponse sourcee.')).toEqual([
      { type: 'citation', value: '[S3]', index: 3 },
      { type: 'text', value: ' Reponse sourcee.' },
    ])
  })

  it('laisse le texte sans marqueur intact', () => {
    expect(splitCitationMarkers('Aucune source ici.')).toEqual([
      { type: 'text', value: 'Aucune source ici.' },
    ])
  })

  it('ignore les marqueurs hors format', () => {
    expect(splitCitationMarkers('Voir [s1] ou [S-2] ou (S1).')).toEqual([
      { type: 'text', value: 'Voir [s1] ou [S-2] ou (S1).' },
    ])
  })

  it('retourne un tableau vide pour un texte vide', () => {
    expect(splitCitationMarkers('')).toEqual([])
    expect(splitCitationMarkers(null)).toEqual([])
  })
})

describe('citationIndex', () => {
  it('extrait un index valide', () => {
    expect(citationIndex('[S12]')).toBe(12)
  })

  it('refuse les formats invalides', () => {
    expect(citationIndex('S1')).toBeNull()
    expect(citationIndex('[s1]')).toBeNull()
    expect(citationIndex(null)).toBeNull()
  })
})
