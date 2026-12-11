import { splitCitationMarkers } from '../../utils/citations.js'

export default function CitationText({
  text,
  onCitationClick,
  activeMarker,
  className = '',
}) {
  const segments = splitCitationMarkers(text)
  return (
    <p className={`message-text ${className}`}>
      {segments.map((segment, index) =>
        segment.type === 'citation' ? (
          <button
            key={`citation-${segment.value}-${index}`}
            type="button"
            className={`citation-marker ${activeMarker === segment.value ? 'active' : ''}`}
            onClick={() => onCitationClick?.(segment.index, segment.value)}
            aria-label={`Voir la source ${segment.value}`}
          >
            {segment.value}
          </button>
        ) : (
          <span key={`text-${index}`}>{segment.value}</span>
        ),
      )}
    </p>
  )
}
