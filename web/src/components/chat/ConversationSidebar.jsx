import { formatRelative } from '../../utils/format.js'

export default function ConversationSidebar({
  conversations,
  selectedId,
  loading,
  busy,
  onSelect,
  onCreate,
  onDelete,
}) {
  return (
    <aside className="conversation-sidebar">
      <div className="conversation-sidebar-head">
        <h3>Conversations</h3>
        <button
          type="button"
          className="button ghost small"
          onClick={onCreate}
          disabled={busy}
        >
          + Nouvelle
        </button>
      </div>

      {loading ? (
        <p className="muted small">Chargement…</p>
      ) : conversations.length === 0 ? (
        <p className="muted small">
          Aucune conversation. Creez-en une pour poser votre premiere question.
        </p>
      ) : (
        <ul className="conversation-list">
          {conversations.map((conversation) => (
            <li
              key={conversation.id}
              className={conversation.id === selectedId ? 'active' : ''}
            >
              <button
                type="button"
                className="conversation-item"
                onClick={() => onSelect(conversation.id)}
              >
                <strong>{conversation.title}</strong>
                <span>
                  {conversation.messageCount} messages · {formatRelative(conversation.updatedAt)}
                </span>
              </button>
              <button
                type="button"
                className="icon-button tiny danger-text"
                aria-label={`Supprimer ${conversation.title}`}
                onClick={() => onDelete(conversation)}
                disabled={busy}
              >
                ×
              </button>
            </li>
          ))}
        </ul>
      )}
    </aside>
  )
}
