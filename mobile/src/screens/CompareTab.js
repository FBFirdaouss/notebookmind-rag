import React, { useState } from 'react'
import { ActivityIndicator, ScrollView, StyleSheet, Text, View } from 'react-native'
import { retrievalApi } from '../api/services'
import { isApiError } from '../api/client'
import { colors } from '../theme'
import { Badge, EmptyState, ErrorBanner, Field, PrimaryButton } from '../components/ui'
import { formatDuration, modeLabel, pageLabel } from '../utils/format'

const STATUS_META = {
  OK: { label: 'Preuves trouvees', tone: 'success' },
  EMPTY: { label: 'Aucune preuve', tone: 'warning' },
  VECTOR_UNAVAILABLE: { label: 'Vectoriel indisponible', tone: 'danger' },
  GRAPH_DISABLED: { label: 'Graphe desactive', tone: 'neutral' },
  GRAPH_NOT_INDEXED: { label: 'Graphe non indexe', tone: 'warning' },
  ERROR: { label: 'Erreur', tone: 'danger' },
}
const MODE_ORDER = ['RAG', 'GRAPH_RAG', 'HYBRID']
const MODE_ACCENTS = { RAG: '#2f3b8f', GRAPH_RAG: '#7c3aed', HYBRID: '#0f766e' }

function ModeCard({ mode }) {
  const meta = STATUS_META[mode.status] || { label: mode.status || 'Inconnu', tone: 'neutral' }
  const chunks = mode.chunks || []
  const facts = mode.facts || []
  return (
    <View style={[styles.card, { borderTopColor: MODE_ACCENTS[mode.mode] || colors.lineStrong }]}>
      <View style={styles.cardHead}>
        <View>
          <Text style={styles.cardTitle}>{modeLabel(mode.mode)}</Text>
          <Badge tone={meta.tone} label={meta.label} />
        </View>
        <Text style={styles.latency}>{formatDuration(mode.latencyMs)}</Text>
      </View>

      <View style={styles.flagsRow}>
        <Text style={[styles.flag, mode.vectorUsed ? styles.flagOn : styles.flagOff]}>
          Vectoriel {mode.vectorUsed ? 'utilise' : 'non utilise'}
        </Text>
        <Text style={[styles.flag, mode.graphUsed ? styles.flagOn : styles.flagOff]}>
          Graphe {mode.graphUsed ? 'utilise' : 'non utilise'}
        </Text>
      </View>

      <Text style={styles.counts}>
        <Text style={styles.countStrong}>{mode.chunkCount ?? chunks.length}</Text> passages ·{' '}
        <Text style={styles.countStrong}>{mode.factCount ?? facts.length}</Text> faits
      </Text>

      {mode.message ? <Text style={styles.message}>{mode.message}</Text> : null}

      {chunks.length > 0 ? (
        <View>
          <Text style={styles.sectionTitle}>Passages</Text>
          {chunks.map((chunk, index) => (
            <View key={`${chunk.chunkId || index}-${index}`} style={styles.passage}>
              <Text style={styles.passageHead}>
                <Text style={styles.passageName}>{chunk.filename || 'Document'}</Text>{' '}
                <Text style={styles.passageMeta}>
                  {pageLabel(chunk.pageStart, chunk.pageEnd)}
                  {typeof chunk.score === 'number' ? ` · ${chunk.score.toFixed(4)}` : ''}
                </Text>
              </Text>
              <Text style={styles.passageExcerpt}>{chunk.excerpt}</Text>
            </View>
          ))}
        </View>
      ) : null}

      {facts.length > 0 ? (
        <View>
          <Text style={styles.sectionTitle}>Faits du graphe</Text>
          {facts.map((fact, index) => (
            <View key={`fact-${index}`} style={styles.passage}>
              <Text style={styles.factText}>{fact.text}</Text>
              {fact.sourceIndexes?.length > 0 ? (
                <Text style={styles.factSources}>
                  {fact.sourceIndexes.map((i) => `[S${i}]`).join(' ')}
                </Text>
              ) : null}
            </View>
          ))}
        </View>
      ) : null}

      {mode.status !== 'OK' && chunks.length === 0 && facts.length === 0 ? (
        <Text style={styles.emptyHint}>
          Ce mode n’a produit aucun element exploitable pour cette question.
        </Text>
      ) : null}
    </View>
  )
}

export default function CompareTab({ notebook }) {
  const [question, setQuestion] = useState('')
  const [result, setResult] = useState(null)
  const [loading, setLoading] = useState(false)
  const [error, setError] = useState(null)
  const [fieldError, setFieldError] = useState(null)

  const submit = async () => {
    const trimmed = question.trim()
    if (!trimmed) {
      setFieldError('Ecrivez une question avant de comparer.')
      return
    }
    setFieldError(null)
    setError(null)
    setLoading(true)
    try {
      const response = await retrievalApi.compare(notebook.id, trimmed)
      setResult(response)
    } catch (caught) {
      setError(isApiError(caught) ? caught : { message: 'La comparaison des modes a echoue.' })
    } finally {
      setLoading(false)
    }
  }

  const orderedModes = result
    ? [...(result.modes || [])].sort(
        (a, b) => MODE_ORDER.indexOf(a.mode) - MODE_ORDER.indexOf(b.mode),
      )
    : []

  return (
    <ScrollView style={styles.flex} contentContainerStyle={styles.content}>
      <Text style={styles.heading}>Comparaison des modes</Text>
      <Text style={styles.subheading}>
        Comparez, pour une meme question, les preuves retrouvees par RAG, GraphRAG et Hybride.
        Aucune reponse n’est generee.
      </Text>

      <ErrorBanner title="Comparaison impossible" error={error} />

      <Field
        label="Question"
        value={question}
        onChangeText={setQuestion}
        placeholder="Que garantit le protocole TCP ?"
        multiline
        numberOfLines={2}
        maxLength={4000}
        editable={!loading}
        error={fieldError}
      />
      <PrimaryButton
        title={loading ? 'Comparaison…' : 'Comparer les modes'}
        onPress={submit}
        loading={loading}
      />

      {loading ? (
        <View style={styles.loadingBox}>
          <ActivityIndicator size="large" color={colors.primary} />
          <Text style={styles.loadingText}>
            Un seul embedding est calcule puis reutilise par RAG et Hybride.
          </Text>
        </View>
      ) : null}

      {!loading && result ? (
        <View>
          <Text style={styles.meta}>
            k = {result.rrfK} · poids graphe = {result.graphWeight}
          </Text>
          {orderedModes.map((mode) => (
            <ModeCard key={mode.mode} mode={mode} />
          ))}
          <Text style={styles.note}>
            Le score n’est comparable qu’a l’interieur d’un meme mode : similarite cosinus pour
            RAG, score RRF pour Hybride, score neutre pour GraphRAG.
          </Text>
        </View>
      ) : null}

      {!loading && !result && !error ? (
        <EmptyState
          icon="⇄"
          title="Aucune comparaison"
          description="Posez une question pour visualiser les passages et les faits retenus par chaque mode."
        />
      ) : null}
    </ScrollView>
  )
}

const styles = StyleSheet.create({
  flex: { flex: 1 },
  content: { padding: 16, paddingBottom: 32 },
  heading: { fontSize: 20, fontWeight: '800', color: colors.ink },
  subheading: { color: colors.muted, fontSize: 13, marginTop: 4, marginBottom: 14, lineHeight: 19 },
  loadingBox: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: 12,
    backgroundColor: colors.surface2,
    borderRadius: 12,
    padding: 14,
    marginTop: 14,
  },
  loadingText: { flex: 1, color: colors.muted, fontSize: 13 },
  meta: {
    backgroundColor: colors.surface2,
    color: colors.muted,
    borderRadius: 8,
    padding: 9,
    fontSize: 12,
    marginTop: 14,
    marginBottom: 10,
  },
  card: {
    backgroundColor: colors.surface,
    borderWidth: 1,
    borderColor: colors.line,
    borderTopWidth: 4,
    borderRadius: 14,
    padding: 13,
    marginBottom: 10,
    gap: 8,
  },
  cardHead: { flexDirection: 'row', justifyContent: 'space-between', alignItems: 'flex-start' },
  cardTitle: { fontSize: 16, fontWeight: '800', color: colors.ink, marginBottom: 4 },
  latency: { fontSize: 11, color: colors.muted },
  flagsRow: { flexDirection: 'row', flexWrap: 'wrap', gap: 6 },
  flag: { fontSize: 11, fontWeight: '600', borderRadius: 999, paddingHorizontal: 8, paddingVertical: 3, overflow: 'hidden' },
  flagOn: { backgroundColor: colors.successSoft, color: colors.success },
  flagOff: { backgroundColor: colors.surface2, color: colors.muted },
  counts: { fontSize: 12, color: colors.muted },
  countStrong: { fontWeight: '800', color: colors.ink, fontSize: 14 },
  message: { fontSize: 12, color: colors.warning, backgroundColor: colors.warningSoft, borderRadius: 8, padding: 7 },
  sectionTitle: {
    fontSize: 11,
    fontWeight: '800',
    textTransform: 'uppercase',
    letterSpacing: 0.8,
    color: colors.muted,
    marginBottom: 6,
    marginTop: 4,
  },
  passage: {
    backgroundColor: colors.surface2,
    borderWidth: 1,
    borderColor: colors.line,
    borderRadius: 8,
    padding: 9,
    marginBottom: 6,
  },
  passageHead: { fontSize: 12 },
  passageName: { fontWeight: '700', color: colors.ink },
  passageMeta: { color: colors.muted, fontSize: 11 },
  passageExcerpt: { fontSize: 12, color: colors.muted, marginTop: 3, lineHeight: 17 },
  factText: { fontSize: 12, color: colors.ink, lineHeight: 17 },
  factSources: { fontSize: 11, fontWeight: '700', color: colors.primary, marginTop: 2 },
  emptyHint: { fontSize: 12, color: colors.muted, fontStyle: 'italic' },
  note: { fontSize: 12, color: colors.muted, marginTop: 4, lineHeight: 17 },
})
