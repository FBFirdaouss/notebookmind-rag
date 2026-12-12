import { useState } from 'react'
import ModeSelector from './ModeSelector.jsx'

export default function AskForm({ mode, onModeChange, onSubmit, disabled }) {
  const [question, setQuestion] = useState('')
  const [localError, setLocalError] = useState(null)

  const submit = async () => {
    const trimmed = question.trim()
    if (!trimmed) {
      setLocalError('Write a question before sending.')
      return
    }
    setLocalError(null)
    try {
      await onSubmit({ question: trimmed, mode })
      setQuestion('')
    } catch {
      // Le parent affiche l'erreur : la question reste disponible pour reessayer.
    }
  }

  return (
    <form
      className="ask-form"
      onSubmit={(event) => {
        event.preventDefault()
        submit()
      }}
    >
      {localError ? <p className="field-error">{localError}</p> : null}
      <div className="ask-input-row">
        <textarea
          value={question}
          onChange={(event) => setQuestion(event.target.value)}
          onKeyDown={(event) => {
            if (event.key === 'Enter' && !event.shiftKey) {
              event.preventDefault()
              if (!disabled) {
                submit()
              }
            }
          }}
          placeholder="Ask a question about your documents…"
          rows={2}
          maxLength={4000}
          disabled={disabled}
          aria-label="Your question"
        />
        <button type="submit" className="button primary ask-submit" disabled={disabled}>
          {disabled ? 'Processing…' : 'Send'}
        </button>
      </div>
      <div className="ask-options">
        <ModeSelector value={mode} onChange={onModeChange} disabled={disabled} compact />
        <span className="ask-help">
          Enter to send, Shift+Enter for a new line.
        </span>
      </div>
    </form>
  )
}
