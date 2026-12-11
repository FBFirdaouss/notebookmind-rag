const MARKER_PATTERN = /\[S(\d+)\]/g

function splitCitationMarkers(text) {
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

function citationIndex(marker) {
  const match = /^\[S(\d+)\]$/.exec(marker || '')
  return match ? Number(match[1]) : null
}

module.exports = { splitCitationMarkers, citationIndex }
