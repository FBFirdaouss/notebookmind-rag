const MODES = [
  {
    id: 'RAG',
    label: 'RAG',
    hint: 'Vector search over passages.',
  },
  {
    id: 'GRAPH_RAG',
    label: 'GraphRAG',
    hint: 'Only graph relations, with no vector fallback.',
  },
  {
    id: 'HYBRID',
    label: 'Hybride',
    hint: 'RRF fusion of vector passages and the graph.',
  },
]

export default function ModeSelector({ value, onChange, disabled = false, compact = false }) {
  return (
    <div className={`mode-selector ${compact ? 'compact' : ''}`} role="radiogroup" aria-label="Retrieval mode">
      {MODES.map((mode) => (
        <button
          key={mode.id}
          type="button"
          role="radio"
          aria-checked={value === mode.id}
          title={mode.hint}
          className={`mode-option ${value === mode.id ? 'active' : ''}`}
          onClick={() => onChange(mode.id)}
          disabled={disabled}
        >
          {mode.label}
        </button>
      ))}
    </div>
  )
}

export { MODES }
