import { useCallback, useEffect, useMemo, useRef, useState } from 'react'
import { chatApi } from '../../api/chat.js'
import { pollMessage } from '../../api/poll.js'
import { isApiError } from '../../api/client.js'
import { newClientRequestId } from '../../utils/requestId.js'
import { truncate } from '../../utils/format.js'
import ConfirmDialog from '../ui/ConfirmDialog.jsx'
import EmptyState from '../ui/EmptyState.jsx'
import ErrorBanner from '../ui/ErrorBanner.jsx'
import { PageLoader } from '../ui/Spinner.jsx'
import ConversationSidebar from './ConversationSidebar.jsx'
import MessageBubble from './MessageBubble.jsx'
import AskForm from './AskForm.jsx'

function byCreatedAt(a, b) {
  const left = new Date(a.createdAt || 0).getTime()
  const right = new Date(b.createdAt || 0).getTime()
  if (left !== right) {
    return left - right
  }
  // A creation identique, la question precede toujours sa reponse.
  if (a.role === b.role) {
    return 0
  }
  return a.role === 'USER' ? -1 : 1
}

function upsertMessage(messages, incoming) {
  const index = messages.findIndex((message) => message.id === incoming.id)
  const next = index === -1 ? [...messages, incoming] : messages.slice()
  if (index !== -1) {
    next[index] = incoming
  }
  return next.sort(byCreatedAt)
}

function errorMessage(caught, fallback) {
  return isApiError(caught) ? caught : { message: fallback }
}

export default function ChatPanel({ notebook }) {
  const [conversations, setConversations] = useState([])
  const [selectedId, setSelectedId] = useState(null)
  const [messages, setMessages] = useState([])
  const [loadingConversations, setLoadingConversations] = useState(true)
  const [loadingMessages, setLoadingMessages] = useState(false)
  const [error, setError] = useState(null)
  const [asking, setAsking] = useState(false)
  const [creating, setCreating] = useState(false)
  const [deleting, setDeleting] = useState(false)
  const [pendingDelete, setPendingDelete] = useState(null)
  const [mode, setMode] = useState('RAG')

  const pollerRef = useRef(null)
  const endRef = useRef(null)
  // Une conversation creee localement est deja vide : inutile de recharger ses
  // messages, ce qui eviterait d'ecraser une question envoyee dans la foulee.
  const skipLoadRef = useRef(null)
  const loadTokenRef = useRef(0)

  const selectedConversation = useMemo(
    () => conversations.find((conversation) => conversation.id === selectedId) || null,
    [conversations, selectedId],
  )

  const abortPolling = useCallback(() => {
    pollerRef.current?.abort()
    pollerRef.current = null
  }, [])

  const refreshConversations = useCallback(async () => {
    const page = await chatApi.listConversations(notebook.id)
    const items = page.content || []
    setConversations(items)
    return items
  }, [notebook.id])

  const followMessages = useCallback(
    (conversationId, pendingMessages) => {
      abortPolling()
      const controller = new AbortController()
      pollerRef.current = controller
      let failed = false

      const follow = async (message) => {
        const finalMessage = await pollMessage({
          conversationId,
          messageId: message.id,
          fetchMessage: (conversation, messageId, signal) =>
            chatApi.getMessage(conversation, messageId, { signal }),
          signal: controller.signal,
          onUpdate: (update) => {
            setMessages((current) => upsertMessage(current, update))
          },
        })
        setMessages((current) => upsertMessage(current, finalMessage))
      }

      Promise.allSettled(pendingMessages.map(follow)).then(async (results) => {
        if (controller.signal.aborted) {
          return
        }
        results.forEach((result) => {
          if (result.status === 'rejected') {
            const reason = result.reason
            if (reason?.name === 'AbortError') {
              return
            }
            failed = true
          }
        })
        if (failed) {
          setError({
            message:
              'Le suivi de la reponse a ete interrompu. Rechargez la conversation pour reprendre.',
          })
        }
        try {
          await refreshConversations()
        } catch {
          // Le rafraichissement du titre n'est pas bloquant.
        }
      })
    },
    [abortPolling, refreshConversations],
  )

  const loadMessages = useCallback(
    async (conversationId) => {
      abortPolling()
      const token = loadTokenRef.current + 1
      loadTokenRef.current = token
      setLoadingMessages(true)
      setError(null)
      setMessages([])
      try {
        const page = await chatApi.listMessages(conversationId)
        if (loadTokenRef.current !== token) {
          return
        }
        const items = page.content || []
        setMessages(items)
        const pending = items.filter((message) => message.processing)
        if (pending.length > 0) {
          followMessages(conversationId, pending)
        }
      } catch (caught) {
        if (loadTokenRef.current === token) {
          setError(errorMessage(caught, 'Chargement des messages impossible.'))
        }
      } finally {
        if (loadTokenRef.current === token) {
          setLoadingMessages(false)
        }
      }
    },
    [abortPolling, followMessages],
  )

  useEffect(() => {
    let active = true
    setLoadingConversations(true)
    setError(null)
    refreshConversations()
      .then((items) => {
        if (!active) {
          return
        }
        if (items.length > 0) {
          setSelectedId((current) =>
            current && items.some((item) => item.id === current) ? current : items[0].id,
          )
        } else {
          setSelectedId(null)
          setMessages([])
        }
      })
      .catch((caught) => {
        if (active) {
          setError(errorMessage(caught, 'Chargement des conversations impossible.'))
        }
      })
      .finally(() => {
        if (active) {
          setLoadingConversations(false)
        }
      })
    return () => {
      active = false
    }
  }, [refreshConversations])

  useEffect(() => {
    if (!selectedId) {
      setMessages([])
      return
    }
    if (skipLoadRef.current === selectedId) {
      skipLoadRef.current = null
      setLoadingMessages(false)
      return
    }
    loadMessages(selectedId)
  }, [selectedId, loadMessages])

  useEffect(
    () => () => {
      abortPolling()
    },
    [abortPolling],
  )

  useEffect(() => {
    endRef.current?.scrollIntoView?.({ block: 'end' })
  }, [messages])

  const createConversation = useCallback(async () => {
    setCreating(true)
    setError(null)
    try {
      const conversation = await chatApi.createConversation(notebook.id)
      skipLoadRef.current = conversation.id
      setConversations((current) => [conversation, ...current])
      setSelectedId(conversation.id)
      setMessages([])
      return conversation
    } finally {
      setCreating(false)
    }
  }, [notebook.id])

  const handleCreate = async () => {
    try {
      await createConversation()
    } catch (caught) {
      setError(errorMessage(caught, 'Creation de la conversation impossible.'))
    }
  }

  const handleDelete = async () => {
    if (!pendingDelete) {
      return
    }
    setDeleting(true)
    setError(null)
    try {
      await chatApi.deleteConversation(notebook.id, pendingDelete.id)
      abortPolling()
      const remaining = conversations.filter((item) => item.id !== pendingDelete.id)
      setConversations(remaining)
      setPendingDelete(null)
      if (selectedId === pendingDelete.id) {
        setSelectedId(remaining[0]?.id ?? null)
        setMessages([])
      }
    } catch (caught) {
      setError(errorMessage(caught, 'Suppression de la conversation impossible.'))
    } finally {
      setDeleting(false)
    }
  }

  const handleAsk = async ({ question, mode: selectedMode }) => {
    setAsking(true)
    setError(null)
    let conversation = selectedConversation
    try {
      if (!conversation) {
        conversation = await createConversation()
      }
      const response = await chatApi.ask(conversation.id, {
        question,
        mode: selectedMode,
        clientRequestId: newClientRequestId(),
      })
      setMessages((current) => {
        let next = upsertMessage(current, response.question)
        next = upsertMessage(next, response.answer)
        return next
      })
      if (response.answer?.processing) {
        followMessages(conversation.id, [response.answer])
      } else {
        try {
          await refreshConversations()
        } catch {
          // Non bloquant.
        }
      }
    } catch (caught) {
      setError(errorMessage(caught, 'Envoi de la question impossible.'))
      throw caught
    } finally {
      setAsking(false)
    }
  }

  if (loadingConversations) {
    return <PageLoader label="Chargement des conversations…" />
  }

  return (
    <div className="panel chat-panel">
      {error ? (
        <ErrorBanner
          title="Conversation"
          message={error.message}
          violations={error.violations}
          traceId={error.traceId}
        />
      ) : null}

      <div className="chat-layout">
        <ConversationSidebar
          conversations={conversations}
          selectedId={selectedId}
          loading={loadingConversations}
          busy={asking || creating || deleting}
          onSelect={setSelectedId}
          onCreate={handleCreate}
          onDelete={setPendingDelete}
        />

        <section className="chat-main" aria-label="Conversation">
          {conversations.length === 0 ? (
            <EmptyState
              icon="✦"
              title="Aucune conversation"
              description="Creez une conversation pour interroger vos documents. Chaque reponse cite le document, la page et l’extrait utilises."
              action={
                <button
                  type="button"
                  className="button primary"
                  onClick={handleCreate}
                  disabled={creating}
                >
                  {creating ? 'Creation…' : 'Nouvelle conversation'}
                </button>
              }
            />
          ) : (
            <>
              <header className="chat-header">
                <div>
                  <h3>{selectedConversation?.title || 'Conversation'}</h3>
                  <p>
                    {selectedConversation
                      ? `${selectedConversation.messageCount} messages`
                      : 'Selectionnez une conversation'}
                    {notebook.graphStatus !== 'INDEXED'
                      ? ' · Graphe non indexe : le mode GraphRAG signalera une erreur.'
                      : ''}
                  </p>
                </div>
              </header>

              <div className="chat-messages" aria-live="polite">
                {loadingMessages ? (
                  <PageLoader label="Chargement des messages…" />
                ) : messages.length === 0 ? (
                  <EmptyState
                    icon="✎"
                    title="Posez votre premiere question"
                    description="Les reponses s’appuient exclusivement sur les passages indexes de ce notebook."
                  />
                ) : (
                  messages.map((message) => (
                    <MessageBubble key={message.id} message={message} />
                  ))
                )}
                <div ref={endRef} />
              </div>

              <AskForm
                mode={mode}
                onModeChange={setMode}
                onSubmit={handleAsk}
                disabled={asking}
              />
            </>
          )}
        </section>
      </div>

      <ConfirmDialog
        open={Boolean(pendingDelete)}
        title="Supprimer cette conversation ?"
        description={
          pendingDelete
            ? `« ${truncate(pendingDelete.title, 80)} » et tous ses messages seront definitivement supprimes.`
            : ''
        }
        confirmLabel="Supprimer"
        busy={deleting}
        onConfirm={handleDelete}
        onCancel={() => setPendingDelete(null)}
      />
    </div>
  )
}
