import React, { useCallback, useEffect, useMemo, useRef, useState } from 'react'
import {
  ActivityIndicator,
  Alert,
  FlatList,
  KeyboardAvoidingView,
  Platform,
  Pressable,
  ScrollView,
  StyleSheet,
  Text,
  TextInput,
  View,
} from 'react-native'
import { chatApi } from '../api/services'
import { pollMessage } from '../api/poll'
import { isApiError } from '../api/client'
import { newClientRequestId } from '../utils/requestId'
import { splitCitationMarkers } from '../utils/citations'
import { colors } from '../theme'
import { Badge, EmptyState, ErrorBanner, GhostButton, LoadingView, PrimaryButton } from '../components/ui'
import {
  formatDateTime,
  messageStatusLabel,
  modeLabel,
  pageLabel,
  truncate,
} from '../utils/format'

const MODES = [
  { id: 'RAG', label: 'RAG' },
  { id: 'GRAPH_RAG', label: 'GraphRAG' },
  { id: 'HYBRID', label: 'Hybride' },
]

function byCreatedAt(a, b) {
  const left = new Date(a.createdAt || 0).getTime()
  const right = new Date(b.createdAt || 0).getTime()
  if (left !== right) return left - right
  if (a.role === b.role) return 0
  return a.role === 'USER' ? -1 : 1
}

function upsertMessage(messages, incoming) {
  const index = messages.findIndex((message) => message.id === incoming.id)
  const next = index === -1 ? [...messages, incoming] : messages.slice()
  if (index !== -1) next[index] = incoming
  return next.sort(byCreatedAt)
}

function toError(caught, fallback) {
  return isApiError(caught) ? caught : { message: fallback }
}

function CitationText({ text, activeMarker, onCitation }) {
  const segments = splitCitationMarkers(text)
  return (
    <Text style={styles.messageText}>
      {segments.map((segment, index) =>
        segment.type === 'citation' ? (
          <Text
            key={`${segment.value}-${index}`}
            style={[
              styles.citationMarker,
              activeMarker === segment.value ? styles.citationMarkerActive : null,
            ]}
            onPress={() => onCitation(segment.value)}
          >
            {segment.value}
          </Text>
        ) : (
          <Text key={`t-${index}`}>{segment.value}</Text>
        ),
      )}
    </Text>
  )
}

function MessageBubble({ message }) {
  const [activeMarker, setActiveMarker] = useState(null)
  const isUser = message.role === 'USER'
  const refused = message.status === 'COMPLETED' && message.grounded === false

  if (isUser) {
    return (
      <View style={[styles.bubble, styles.bubbleUser]}>
        <Text style={styles.metaUser}>
          Vous · {formatDateTime(message.createdAt)}
        </Text>
        <Text style={[styles.messageText, styles.messageTextUser]}>{message.content}</Text>
      </View>
    )
  }

  return (
    <View style={[styles.bubble, styles.bubbleAssistant, refused ? styles.bubbleRefused : null]}>
      <View style={styles.metaRow}>
        <Text style={styles.assistantName}>NotebookMind</Text>
        <Badge tone="neutral" label={modeLabel(message.mode)} />
        {message.processing ? (
          <Badge tone="progress" label={messageStatusLabel(message.status)} />
        ) : message.status === 'FAILED' ? (
          <Badge tone="danger" label="Echec" />
        ) : refused ? (
          <Badge tone="warning" label="Information absente" />
        ) : (
          <Badge tone="success" label="Sourcee" />
        )}
      </View>
      <Text style={styles.meta}>{formatDateTime(message.createdAt)}</Text>

      {message.processing ? (
        <View style={styles.processingRow}>
          <ActivityIndicator size="small" color={colors.primary} />
          <Text style={styles.processingText}>{messageStatusLabel(message.status)}…</Text>
        </View>
      ) : null}

      {!message.processing && message.status === 'FAILED' ? (
        <View style={styles.failureBox}>
          <Text style={styles.failureCode}>{message.errorCode || 'CHAT_PROCESSING_FAILED'}</Text>
          <Text style={styles.failureText}>
            {message.errorMessage || 'La reponse n’a pas pu etre generee.'}
          </Text>
        </View>
      ) : null}

      {message.content ? (
        <CitationText
          text={message.content}
          activeMarker={activeMarker}
          onCitation={setActiveMarker}
        />
      ) : null}

      {message.sources?.length > 0 ? (
        <View style={styles.sources}>
          <Text style={styles.sourcesTitle}>Sources ({message.sources.length})</Text>
          {message.sources.map((source) => (
            <Pressable
              key={`${message.id}-${source.marker}`}
              style={[
                styles.sourceCard,
                activeMarker === source.marker ? styles.sourceCardActive : null,
              ]}
              onPress={() => setActiveMarker(source.marker)}
            >
              <Text style={styles.sourceHead}>
                <Text style={styles.sourceMarker}>{source.marker}</Text>{' '}
                <Text style={styles.sourceName}>{source.filename}</Text>{' '}
                <Text style={styles.sourcePage}>
                  {pageLabel(source.pageStart, source.pageEnd)}
                </Text>
              </Text>
              <Text style={styles.sourceExcerpt}>{source.excerpt}</Text>
              {typeof source.score === 'number' ? (
                <Text style={styles.sourceScore}>score {source.score.toFixed(3)}</Text>
              ) : null}
            </Pressable>
          ))}
        </View>
      ) : null}

      {!message.processing && message.status === 'COMPLETED' ? (
        <Text style={styles.foot}>
          {[message.model, message.promptTokens ? `${message.promptTokens} tok entree` : null,
            message.completionTokens ? `${message.completionTokens} tok sortie` : null]
            .filter(Boolean)
            .join(' · ')}
        </Text>
      ) : null}
    </View>
  )
}

export default function ChatTab({ notebook }) {
  const [conversations, setConversations] = useState([])
  const [selectedId, setSelectedId] = useState(null)
  const [messages, setMessages] = useState([])
  const [loadingConversations, setLoadingConversations] = useState(true)
  const [loadingMessages, setLoadingMessages] = useState(false)
  const [error, setError] = useState(null)
  const [question, setQuestion] = useState('')
  const [mode, setMode] = useState('RAG')
  const [asking, setAsking] = useState(false)

  const pollerRef = useRef(null)
  const listRef = useRef(null)
  const skipLoadRef = useRef(null)
  const loadTokenRef = useRef(0)

  const selectedConversation = useMemo(
    () => conversations.find((c) => c.id === selectedId) || null,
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
    (conversationId, pending) => {
      abortPolling()
      const controller = new AbortController()
      pollerRef.current = controller

      const follow = async (message) => {
        const finalMessage = await pollMessage({
          conversationId,
          messageId: message.id,
          fetchMessage: (cid, mid, signal) => chatApi.getMessage(cid, mid, { signal }),
          signal: controller.signal,
          onUpdate: (update) => setMessages((current) => upsertMessage(current, update)),
        })
        setMessages((current) => upsertMessage(current, finalMessage))
      }

      Promise.allSettled(pending.map(follow)).then(async (results) => {
        if (controller.signal.aborted) return
        const failed = results.some(
          (result) => result.status === 'rejected' && result.reason?.name !== 'AbortError',
        )
        if (failed) {
          setError({
            message:
              'Le suivi de la reponse a ete interrompu. Rechargez la conversation pour reprendre.',
          })
        }
        try {
          await refreshConversations()
        } catch {
          // Non bloquant.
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
        if (loadTokenRef.current !== token) return
        const items = page.content || []
        setMessages(items)
        const pending = items.filter((message) => message.processing)
        if (pending.length > 0) {
          followMessages(conversationId, pending)
        }
      } catch (caught) {
        if (loadTokenRef.current === token) {
          setError(toError(caught, 'Chargement des messages impossible.'))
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
    refreshConversations()
      .then((items) => {
        if (!active) return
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
        if (active) setError(toError(caught, 'Chargement des conversations impossible.'))
      })
      .finally(() => {
        if (active) setLoadingConversations(false)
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

  useEffect(() => abortPolling, [abortPolling])

  useEffect(() => {
    if (messages.length > 0) {
      listRef.current?.scrollToEnd?.({ animated: true })
    }
  }, [messages.length])

  const createConversation = useCallback(async () => {
    const conversation = await chatApi.createConversation(notebook.id)
    skipLoadRef.current = conversation.id
    setConversations((current) => [conversation, ...current])
    setSelectedId(conversation.id)
    setMessages([])
    return conversation
  }, [notebook.id])

  const handleCreate = async () => {
    try {
      await createConversation()
    } catch (caught) {
      setError(toError(caught, 'Creation de la conversation impossible.'))
    }
  }

  const confirmDeleteConversation = (conversation) => {
    Alert.alert(
      'Supprimer cette conversation ?',
      `« ${truncate(conversation.title, 80)} » et tous ses messages seront supprimes.`,
      [
        { text: 'Annuler', style: 'cancel' },
        {
          text: 'Supprimer',
          style: 'destructive',
          onPress: async () => {
            try {
              await chatApi.deleteConversation(notebook.id, conversation.id)
              abortPolling()
              const remaining = conversations.filter((item) => item.id !== conversation.id)
              setConversations(remaining)
              if (selectedId === conversation.id) {
                setSelectedId(remaining[0]?.id ?? null)
                setMessages([])
              }
            } catch (caught) {
              setError(toError(caught, 'Suppression impossible.'))
            }
          },
        },
      ],
    )
  }

  const handleAsk = async () => {
    const trimmed = question.trim()
    if (!trimmed) {
      setError({ message: 'Ecrivez une question avant d’envoyer.' })
      return
    }
    setAsking(true)
    setError(null)
    try {
      let conversation = selectedConversation
      if (!conversation) {
        conversation = await createConversation()
      }
      const response = await chatApi.ask(conversation.id, {
        question: trimmed,
        mode,
        clientRequestId: newClientRequestId(),
      })
      setQuestion('')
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
      setError(toError(caught, 'Envoi de la question impossible.'))
    } finally {
      setAsking(false)
    }
  }

  if (loadingConversations) {
    return <LoadingView label="Chargement des conversations…" />
  }

  return (
    <KeyboardAvoidingView
      style={styles.flex}
      behavior={Platform.OS === 'ios' ? 'padding' : undefined}
      keyboardVerticalOffset={Platform.OS === 'ios' ? 90 : 0}
    >
      <View style={styles.flex}>
        <ScrollView horizontal showsHorizontalScrollIndicator={false} style={styles.convBar}>
          <Pressable style={styles.newConv} onPress={handleCreate} accessibilityRole="button">
            <Text style={styles.newConvText}>+ Nouvelle</Text>
          </Pressable>
          {conversations.map((conversation) => (
            <View
              key={conversation.id}
              style={[styles.convChip, conversation.id === selectedId ? styles.convChipActive : null]}
            >
              <Pressable onPress={() => setSelectedId(conversation.id)}>
                <Text
                  style={[
                    styles.convChipText,
                    conversation.id === selectedId ? styles.convChipTextActive : null,
                  ]}
                  numberOfLines={1}
                >
                  {conversation.title}
                </Text>
              </Pressable>
              <Pressable
                onPress={() => confirmDeleteConversation(conversation)}
                hitSlop={8}
                accessibilityLabel={`Supprimer ${conversation.title}`}
              >
                <Text style={styles.convDelete}>×</Text>
              </Pressable>
            </View>
          ))}
        </ScrollView>

        <ErrorBanner title="Conversation" error={error} />

        {conversations.length === 0 ? (
          <View style={styles.emptyWrap}>
            <EmptyState
              icon="✦"
              title="Aucune conversation"
              description="Creez une conversation pour interroger vos documents. Chaque reponse cite le document, la page et l’extrait utilises."
            >
              <PrimaryButton title="Nouvelle conversation" onPress={handleCreate} style={styles.emptyButton} />
            </EmptyState>
          </View>
        ) : (
          <>
            <FlatList
              ref={listRef}
              style={styles.messages}
              contentContainerStyle={styles.messagesContent}
              data={messages}
              keyExtractor={(item) => item.id}
              onContentSizeChange={() => listRef.current?.scrollToEnd({ animated: false })}
              ListEmptyComponent={
                loadingMessages ? (
                  <LoadingView label="Chargement des messages…" />
                ) : (
                  <EmptyState
                    icon="✎"
                    title="Posez votre premiere question"
                    description="Les reponses s’appuient exclusivement sur les passages indexes de ce notebook."
                  />
                )
              }
              renderItem={({ item }) => <MessageBubble message={item} />}
            />

            <View style={styles.askArea}>
              <View style={styles.modeRow}>
                {MODES.map((item) => (
                  <Pressable
                    key={item.id}
                    style={[styles.modeOption, mode === item.id ? styles.modeOptionActive : null]}
                    onPress={() => setMode(item.id)}
                    disabled={asking}
                    accessibilityRole="radio"
                    accessibilityState={{ selected: mode === item.id, disabled: asking }}
                  >
                    <Text
                      style={[styles.modeOptionText, mode === item.id ? styles.modeOptionTextActive : null]}
                    >
                      {item.label}
                    </Text>
                  </Pressable>
                ))}
                {notebook.graphStatus !== 'INDEXED' ? (
                  <Text style={styles.modeHint}>Graphe non indexe : GraphRAG signalera une erreur.</Text>
                ) : null}
              </View>
              <View style={styles.askRow}>
                <TextInput
                  style={styles.askInput}
                  value={question}
                  onChangeText={setQuestion}
                  placeholder="Posez une question sur vos documents…"
                  placeholderTextColor={colors.muted}
                  multiline
                  maxLength={4000}
                  editable={!asking}
                  returnKeyType="send"
                  onSubmitEditing={handleAsk}
                />
                <PrimaryButton
                  title={asking ? '…' : 'Envoyer'}
                  onPress={handleAsk}
                  loading={asking}
                  style={styles.askButton}
                />
              </View>
            </View>
          </>
        )}
      </View>
    </KeyboardAvoidingView>
  )
}

const styles = StyleSheet.create({
  flex: { flex: 1 },
  convBar: { flexGrow: 0, paddingHorizontal: 12, paddingVertical: 10 },
  newConv: {
    backgroundColor: colors.surface2,
    borderWidth: 1,
    borderColor: colors.line,
    borderRadius: 999,
    paddingHorizontal: 12,
    paddingVertical: 7,
    marginRight: 8,
  },
  newConvText: { fontWeight: '700', color: colors.primary, fontSize: 13 },
  convChip: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: 4,
    backgroundColor: colors.surface2,
    borderWidth: 1,
    borderColor: colors.line,
    borderRadius: 999,
    paddingHorizontal: 12,
    paddingVertical: 7,
    marginRight: 8,
    maxWidth: 200,
  },
  convChipActive: { backgroundColor: colors.primary, borderColor: colors.primary },
  convChipText: { fontSize: 13, fontWeight: '600', color: colors.ink, maxWidth: 150 },
  convChipTextActive: { color: '#fff' },
  convDelete: { fontSize: 16, color: colors.muted, fontWeight: '700', paddingHorizontal: 2 },
  emptyWrap: { padding: 16 },
  emptyButton: { marginTop: 12 },
  messages: { flex: 1, backgroundColor: '#fbf8f0' },
  messagesContent: { padding: 12, paddingBottom: 20, gap: 10 },
  bubble: {
    maxWidth: '92%',
    borderRadius: 16,
    borderWidth: 1,
    borderColor: colors.line,
    backgroundColor: colors.surface,
    padding: 12,
    gap: 6,
  },
  bubbleUser: {
    alignSelf: 'flex-end',
    backgroundColor: colors.primary,
    borderColor: colors.primary,
  },
  bubbleAssistant: { alignSelf: 'flex-start' },
  bubbleRefused: { backgroundColor: '#fffaf0', borderColor: '#efdcae' },
  metaRow: { flexDirection: 'row', alignItems: 'center', gap: 6, flexWrap: 'wrap' },
  metaUser: { color: 'rgba(255,255,255,0.8)', fontSize: 11, marginBottom: 4 },
  meta: { fontSize: 11, color: colors.muted },
  assistantName: { fontWeight: '800', color: colors.primary, fontSize: 13 },
  messageText: { fontSize: 14, lineHeight: 20, color: colors.ink },
  messageTextUser: { color: '#fff' },
  citationMarker: {
    backgroundColor: colors.accentSoft,
    color: '#7a5410',
    fontWeight: '800',
    fontSize: 12,
    overflow: 'hidden',
    borderRadius: 4,
  },
  citationMarkerActive: { backgroundColor: colors.accent, color: '#41300a' },
  processingRow: { flexDirection: 'row', alignItems: 'center', gap: 8 },
  processingText: { color: colors.muted, fontSize: 13 },
  failureBox: {
    backgroundColor: colors.dangerSoft,
    borderRadius: 8,
    padding: 8,
  },
  failureCode: { color: '#6f1b16', fontWeight: '800', fontSize: 11, marginBottom: 2 },
  failureText: { color: '#6f1b16', fontSize: 13 },
  sources: { borderTopWidth: 1, borderTopColor: colors.line, paddingTop: 8, gap: 6 },
  sourcesTitle: {
    fontSize: 11,
    fontWeight: '800',
    textTransform: 'uppercase',
    letterSpacing: 0.8,
    color: colors.muted,
  },
  sourceCard: {
    backgroundColor: colors.surface2,
    borderWidth: 1,
    borderColor: colors.line,
    borderRadius: 8,
    padding: 8,
  },
  sourceCardActive: { borderColor: colors.accent, backgroundColor: '#fffaf0' },
  sourceHead: { fontSize: 12 },
  sourceMarker: { fontWeight: '800', color: colors.primary },
  sourceName: { fontWeight: '700', color: colors.ink },
  sourcePage: { color: colors.muted, fontSize: 11 },
  sourceExcerpt: { fontSize: 12, color: colors.muted, marginTop: 3, lineHeight: 17 },
  sourceScore: { fontSize: 10, color: colors.muted, marginTop: 3 },
  foot: { fontSize: 11, color: colors.muted },
  askArea: {
    backgroundColor: colors.surface,
    borderTopWidth: 1,
    borderTopColor: colors.line,
    padding: 10,
    gap: 8,
  },
  modeRow: { flexDirection: 'row', alignItems: 'center', gap: 6, flexWrap: 'wrap' },
  modeOption: {
    borderRadius: 999,
    paddingHorizontal: 12,
    paddingVertical: 6,
    backgroundColor: colors.surface2,
  },
  modeOptionActive: { backgroundColor: colors.primary },
  modeOptionText: { fontSize: 12, fontWeight: '700', color: colors.muted },
  modeOptionTextActive: { color: '#fff' },
  modeHint: { fontSize: 11, color: colors.muted, flexShrink: 1 },
  askRow: { flexDirection: 'row', gap: 8, alignItems: 'flex-end' },
  askInput: {
    flex: 1,
    maxHeight: 110,
    borderWidth: 1,
    borderColor: colors.lineStrong,
    borderRadius: 10,
    backgroundColor: colors.surface,
    paddingHorizontal: 10,
    paddingVertical: 9,
    fontSize: 14,
    color: colors.ink,
  },
  askButton: { paddingHorizontal: 14 },
})
