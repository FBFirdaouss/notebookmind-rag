import { citationIndex } from '../../utils/citations.js'
import { pageLabel } from '../../utils/format.js'

export function sourceDomId(messageId, marker) {
  const index = citationIndex(marker) ?? marker
  return `source-${messageId}-${index}`
}

export default function SourceList({ messageId, sources, activeMarker, onSelect }) {
  if (!sources || sources.length === 0) {
    return null
  }
  return (
    <section className="sources" aria-label="Sources de la reponse">
      <h4>
        Sources <span>{sources.length}</span>
      </h4>
      <ol className="source-list">
        {sources.map((source) => (
          <li
            key={`${messageId}-${source.marker}`}
            id={sourceDomId(messageId, source.marker)}
            className={`source-card ${activeMarker === source.marker ? 'active' : ''}`}
            onClick={() => onSelect?.(source.marker)}
          >
            <div className="source-head">
              <span className="source-marker">{source.marker}</span>
              <strong title={source.filename}>{source.filename}</strong>
              <span className="source-page">{pageLabel(source.pageStart, source.pageEnd)}</span>
            </div>
            <p>{source.excerpt}</p>
            {typeof source.score === 'number' ? (
              <span className="source-score">score {source.score.toFixed(3)}</span>
            ) : null}
          </li>
        ))}
      </ol>
    </section>
  )
}
