const MARKER_PATTERN = /\[S(\d+)\]/g

/**
 * Chunked un texte en segments texte / citation.
 *
 * Exemple : "TCP garantit l'ordre [S1]." donne un segment texte, une citation [S1],
 * puis un segment texte. Les marqueurs hors format restent du texte.
 */
export function splitCitationMarkers(text) {
  if (!text) {
    return []
  }
  const segments = []
  let lastIndex = 0
  MARKER_PATTERN.lastIndex = 0
  let match = MARKER_PATTERN.exec(text)
  while (match) {
    if (match.index > lastIndex) {
      segments.push({ type: 'text', value: text.slice(lastIndex, match.index) })
    }
    segments.push({
      type: 'citation',
      value: match[0],
      index: Number(match[1]),
    })
    lastIndex = match.index + match[0].length
    match = MARKER_PATTERN.exec(text)
  }
  if (lastIndex < text.length) {
    segments.push({ type: 'text', value: text.slice(lastIndex) })
  }
  return segments
}

export function citationIndex(marker) {
  const match = /^\[S(\d+)\]$/.exec(marker || '')
  return match ? Number(match[1]) : null
}
