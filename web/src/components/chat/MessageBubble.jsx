import { useState } from 'react'
import Badge from '../ui/Badge.jsx'
import Spinner from '../ui/Spinner.jsx'
import CitationText from './CitationText.jsx'
import SourceList, { sourceDomId } from './SourceList.jsx'
import {
  formatDateTime,
  messageStatusLabel,
  modeLabel,
  statusTone,
} from '../../utils/format.js'

export default function MessageBubble({ message }) {
  const [activeMarker, setActiveMarker] = useState(null)
  const isUser = message.role === 'USER'
  const processing = message.processing
  const refused = message.status === 'COMPLETED' && message.grounded === false

  const handleCitation = (index, marker) => {
    setActiveMarker(marker)
    const element = document.getElementById(sourceDomId(message.id, marker))
    element?.scrollIntoView({ behavior: 'smooth', block: 'nearest' })
  }

  if (isUser) {
    return (
      <article className="message message-user">
        <div className="message-meta">
          <span>Vous</span>
          <time dateTime={message.createdAt}>{formatDateTime(message.createdAt)}</time>
        </div>
        <p className="message-text">{message.content}</p>
      </article>
    )
  }

  return (
    <article className={`message message-assistant ${refused ? 'refused' : ''}`}>
      <div className="message-meta">
        <span className="assistant-name">NotebookMind</span>
        <Badge tone="neutral">{modeLabel(message.mode)}</Badge>
        {processing ? (
          <Badge tone="progress">
            <Spinner size="xs" label={messageStatusLabel(message.status)} />
            {messageStatusLabel(message.status)}
          </Badge>
        ) : message.status === 'FAILED' ? (
          <Badge tone="danger">Echec du traitement</Badge>
        ) : refused ? (
          <Badge tone="warning">Information absente</Badge>
        ) : (
          <Badge tone={statusTone('COMPLETED')}>Sourcee</Badge>
        )}
        <time dateTime={message.createdAt}>{formatDateTime(message.createdAt)}</time>
      </div>

      {processing ? (
        <div className="message-processing">
          <Spinner size="sm" />
          <span>{messageStatusLabel(message.status)}…</span>
        </div>
      ) : null}

      {!processing && message.status === 'FAILED' ? (
        <div className="message-failure">
          <strong>{message.errorCode || 'CHAT_PROCESSING_FAILED'}</strong>
          <p>{message.errorMessage || 'La reponse n’a pas pu etre generee.'}</p>
        </div>
      ) : null}

      {message.content ? (
        <CitationText
          text={message.content}
          onCitationClick={handleCitation}
          activeMarker={activeMarker}
        />
      ) : null}

      <SourceList
        messageId={message.id}
        sources={message.sources}
        activeMarker={activeMarker}
        onSelect={setActiveMarker}
      />

      {!processing && message.status === 'COMPLETED' ? (
        <div className="message-foot">
          {message.model ? <span>{message.model}</span> : null}
          {message.promptTokens ? <span>{message.promptTokens} tokens en entree</span> : null}
          {message.completionTokens ? (
            <span>{message.completionTokens} tokens en sortie</span>
          ) : null}
        </div>
      ) : null}
    </article>
  )
}
