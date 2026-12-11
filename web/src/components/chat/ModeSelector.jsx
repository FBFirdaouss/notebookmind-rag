const MODES = [
  {
    id: 'RAG',
    label: 'RAG',
    hint: 'Recherche vectorielle dans les passages.',
  },
  {
    id: 'GRAPH_RAG',
    label: 'GraphRAG',
    hint: 'Uniquement les relations du graphe, sans repli vectoriel.',
  },
  {
    id: 'HYBRID',
    label: 'Hybride',
    hint: 'Fusion RRF des passages vectoriels et du graphe.',
  },
]

export default function ModeSelector({ value, onChange, disabled = false, compact = false }) {
  return (
    <div className={`mode-selector ${compact ? 'compact' : ''}`} role="radiogroup" aria-label="Mode de recuperation">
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
