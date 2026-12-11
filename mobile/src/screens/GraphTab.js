import React, { useCallback, useEffect, useMemo, useRef, useState } from 'react'
import {
  ActivityIndicator,
  Alert,
  Pressable,
  RefreshControl,
  ScrollView,
  StyleSheet,
  Text,
  View,
} from 'react-native'
import { graphApi } from '../api/services'
import { isApiError } from '../api/client'
import { colors } from '../theme'
import { Badge, EmptyState, ErrorBanner, Field, GhostButton, LoadingView, PrimaryButton } from '../components/ui'
import { graphStatusLabel, statusTone } from '../utils/format'

const DEPTHS = [1, 2]

function toError(caught, fallback) {
  return isApiError(caught) ? caught : { message: fallback }
}

export default function GraphTab({ notebook, onNotebookChanged }) {
  const [graph, setGraph] = useState(null)
  const [view, setView] = useState(null)
  const [selectedId, setSelectedId] = useState(null)
  const [loading, setLoading] = useState(true)
  const [refreshing, setRefreshing] = useState(false)
  const [viewLoading, setViewLoading] = useState(false)
  const [error, setError] = useState(null)
  const [searchText, setSearchText] = useState('')
  const [searchResults, setSearchResults] = useState(null)
  const [searching, setSearching] = useState(false)
  const [depth, setDepth] = useState(2)
  const [reindexing, setReindexing] = useState(false)

  const changedRef = useRef(onNotebookChanged)
  changedRef.current = onNotebookChanged
  const lastStatusRef = useRef(notebook.graphStatus)

  const load = useCallback(
    async ({ silent = false } = {}) => {
      if (!silent) setError(null)
      try {
        const data = await graphApi.overview(notebook.id)
        setGraph(data)
        if (!silent) {
          setView({
            kind: 'overview',
            nodes: data.nodes || [],
            edges: data.edges || [],
            truncated: Boolean(data.truncated),
          })
          setSelectedId(null)
        }
        if (data.status !== lastStatusRef.current) {
          lastStatusRef.current = data.status
          if (data.status === 'INDEXED' || data.status === 'FAILED') {
            changedRef.current?.()
          }
        }
      } catch (caught) {
        if (!silent) setError(toError(caught, 'Chargement du graphe impossible.'))
      } finally {
        if (!silent) {
          setLoading(false)
          setRefreshing(false)
        }
      }
    },
    [notebook.id],
  )

  useEffect(() => {
    load()
  }, [load])

  const indexing = graph?.status === 'INDEXING' || notebook.graphStatus === 'INDEXING'
  useEffect(() => {
    if (!indexing) return undefined
    const id = setInterval(() => load({ silent: true }), 2000)
    return () => clearInterval(id)
  }, [indexing, load])

  const selectedNode = useMemo(
    () => (view?.nodes || []).find((node) => node.id === selectedId) || null,
    [view, selectedId],
  )
  const nameById = useMemo(() => {
    const map = new Map()
    ;(view?.nodes || []).forEach((node) => map.set(node.id, node.name))
    ;(graph?.nodes || []).forEach((node) => {
      if (!map.has(node.id)) map.set(node.id, node.name)
    })
    return map
  }, [view, graph])

  const handleSearch = async () => {
    const query = searchText.trim()
    if (!query) {
      setSearchResults(null)
      return
    }
    setSearching(true)
    setError(null)
    try {
      const result = await graphApi.search(notebook.id, query)
      setSearchResults(result.nodes || [])
    } catch (caught) {
      setError(toError(caught, 'Recherche dans le graphe impossible.'))
    } finally {
      setSearching(false)
    }
  }

  const openNeighborhood = async (entityId, requestedDepth = depth) => {
    setViewLoading(true)
    setError(null)
    try {
      const result = await graphApi.neighborhood(notebook.id, entityId, requestedDepth)
      setView({
        kind: 'neighborhood',
        nodes: result.nodes || [],
        edges: result.edges || [],
        truncated: Boolean(result.truncated),
        centerId: result.entityId,
        depth: result.depth,
      })
      setSelectedId(result.entityId)
      setDepth(requestedDepth)
    } catch (caught) {
      setError(toError(caught, 'Exploration du voisinage impossible.'))
    } finally {
      setViewLoading(false)
    }
  }

  const backToOverview = () => {
    if (graph) {
      setView({
        kind: 'overview',
        nodes: graph.nodes || [],
        edges: graph.edges || [],
        truncated: Boolean(graph.truncated),
      })
    }
    setSelectedId(null)
  }

  const confirmReindex = () => {
    Alert.alert(
      'Reconstruire le graphe ?',
      'Le graphe entier sera supprime puis reconstruit a partir des chunks indexes. Les documents et les conversations ne sont pas modifies.',
      [
        { text: 'Annuler', style: 'cancel' },
        {
          text: 'Reconstruire',
          onPress: async () => {
            setReindexing(true)
            setError(null)
            try {
              const updated = await graphApi.reindex(notebook.id)
              setGraph(updated)
              setView({
                kind: 'overview',
                nodes: updated.nodes || [],
                edges: updated.edges || [],
                truncated: Boolean(updated.truncated),
              })
              setSelectedId(null)
              setSearchResults(null)
              lastStatusRef.current = updated.status
              changedRef.current?.()
            } catch (caught) {
              setError(toError(caught, 'Reindexation du graphe impossible.'))
            } finally {
              setReindexing(false)
            }
          },
        },
      ],
    )
  }

  if (loading && !graph) {
    return <LoadingView label="Chargement du graphe…" />
  }

  const status = graph?.status || notebook.graphStatus
  const nodeCount = graph?.nodeCount ?? view?.nodes.length ?? 0
  const edgeCount = graph?.edgeCount ?? view?.edges.length ?? 0

  return (
    <ScrollView
      style={styles.flex}
      contentContainerStyle={styles.content}
      refreshControl={
        <RefreshControl
          refreshing={refreshing}
          onRefresh={() => {
            setRefreshing(true)
            load()
          }}
          colors={[colors.primary]}
        />
      }
    >
      <View style={styles.headerRow}>
        <View style={styles.headerText}>
          <Text style={styles.heading}>Graphe de connaissances</Text>
          <Text style={styles.subheading}>
            {nodeCount} entites · {edgeCount} relations. Reconstruit a partir des documents.
          </Text>
        </View>
        <Badge tone={statusTone(status)} label={graphStatusLabel(status)} />
      </View>

      <ErrorBanner title="Graphe de connaissances" error={error} />

      {graph && graph.enabled === false ? (
        <Text style={styles.noteDanger}>
          Le graphe de connaissances est desactive par la configuration du serveur.
        </Text>
      ) : null}
      {graph?.truncated ? (
        <Text style={styles.note}>
          La vue est tronquee par la limite du serveur : utilisez la recherche pour cibler une
          entite.
        </Text>
      ) : null}

      {indexing ? (
        <View style={styles.progressBox}>
          <ActivityIndicator size="large" color={colors.progress} />
          <View style={styles.progressText}>
            <Text style={styles.progressTitle}>Reconstruction du graphe en cours…</Text>
            <Text style={styles.progressHint}>
              L’extraction continue en arriere-plan ; cette page se rafraichit automatiquement.
            </Text>
          </View>
        </View>
      ) : status === 'NOT_INDEXED' ? (
        <EmptyState
          icon="◈"
          title="Aucun graphe pour ce notebook"
          description="Importez des documents puis lancez la reindexation. Le graphe est un index reconstructible : il ne remplace jamais le texte source."
        >
          <PrimaryButton
            title="Construire le graphe"
            onPress={confirmReindex}
            loading={reindexing}
            disabled={graph?.enabled === false}
            style={styles.emptyButton}
          />
        </EmptyState>
      ) : status === 'FAILED' ? (
        <EmptyState
          icon="!"
          title="La construction du graphe a echoue"
          description="Verifiez la cle Gemini et les journaux du serveur, puis relancez la reindexation."
        >
          <PrimaryButton
            title="Relancer la reindexation"
            onPress={confirmReindex}
            loading={reindexing}
            style={styles.emptyButton}
          />
        </EmptyState>
      ) : (
        <View>
          <Field
            label="Rechercher une entite"
            value={searchText}
            onChangeText={setSearchText}
            placeholder="TCP, protocole, latence…"
            maxLength={120}
            returnKeyType="search"
            onSubmitEditing={handleSearch}
            editable={!searching}
          />
          <PrimaryButton
            title={searching ? 'Recherche…' : 'Rechercher'}
            onPress={handleSearch}
            loading={searching}
          />

          {searchResults ? (
            searchResults.length === 0 ? (
              <Text style={styles.note}>Aucune entite ne correspond a « {searchText.trim()} ».</Text>
            ) : (
              <View style={styles.chipsRow}>
                {searchResults.map((node) => (
                  <Pressable
                    key={node.id}
                    style={styles.chip}
                    onPress={() => {
                      setSelectedId(node.id)
                      openNeighborhood(node.id)
                    }}
                  >
                    <Text style={styles.chipTitle}>{node.name}</Text>
                    <Text style={styles.chipHint}>
                      {node.type} · {node.chunkCount} chunks
                    </Text>
                  </Pressable>
                ))}
              </View>
            )
          ) : null}

          {view?.kind === 'neighborhood' ? (
            <View style={styles.viewHead}>
              <Text style={styles.viewHeadText}>
                Voisinage · profondeur {view.depth || depth}
              </Text>
              <GhostButton title="Vue d’ensemble" onPress={backToOverview} />
            </View>
          ) : null}
          {view?.truncated ? (
            <Text style={styles.note}>Sous-graphe tronque par la limite de noeuds ou d’aretes.</Text>
          ) : null}

          {viewLoading ? (
            <LoadingView label="Exploration du voisinage…" />
          ) : !view || view.nodes.length === 0 ? (
            <EmptyState
              icon="◇"
              title="Graphe vide"
              description="Aucune entite n’a ete extraite. Verifiez que les documents sont prets puis relancez la reindexation."
            >
              <PrimaryButton
                title="Relancer la reindexation"
                onPress={confirmReindex}
                loading={reindexing}
                style={styles.emptyButton}
              />
            </EmptyState>
          ) : (
            <View>
              <Text style={styles.sectionTitle}>
                Entites ({view.nodes.length})
              </Text>
              {view.nodes.map((node) => (
                <Pressable
                  key={node.id}
                  style={[
                    styles.nodeCard,
                    node.id === selectedId ? styles.nodeCardSelected : null,
                  ]}
                  onPress={() => setSelectedId(node.id)}
                >
                  <Text style={styles.nodeName}>{node.name}</Text>
                  <Text style={styles.nodeMeta}>
                    {node.type} · {node.chunkCount} chunks · {node.documentCount} documents
                  </Text>
                </Pressable>
              ))}

              {selectedNode ? (
                <View style={styles.detailsCard}>
                  <Text style={styles.detailsTitle}>{selectedNode.name}</Text>
                  <Badge tone="neutral" label={selectedNode.type} />
                  <Text style={styles.detailsDescription}>
                    {selectedNode.description || 'Aucune description fournie par l’extraction.'}
                  </Text>
                  {selectedNode.aliases?.length > 0 ? (
                    <Text style={styles.detailsAliases}>
                      Alias : {selectedNode.aliases.join(', ')}
                    </Text>
                  ) : null}
                  <Text style={styles.depthLabel}>Profondeur d’exploration</Text>
                  <View style={styles.modeRow}>
                    {DEPTHS.map((value) => (
                      <Pressable
                        key={value}
                        style={[styles.modeOption, depth === value ? styles.modeOptionActive : null]}
                        onPress={() => setDepth(value)}
                      >
                        <Text
                          style={[
                            styles.modeOptionText,
                            depth === value ? styles.modeOptionTextActive : null,
                          ]}
                        >
                          {value} saut{value > 1 ? 's' : ''}
                        </Text>
                      </Pressable>
                    ))}
                  </View>
                  <PrimaryButton
                    title="Explorer le voisinage"
                    onPress={() => openNeighborhood(selectedNode.id, depth)}
                    loading={viewLoading}
                  />
                </View>
              ) : (
                <Text style={styles.hint}>Touchez une entite pour voir son detail.</Text>
              )}

              {view.edges?.length > 0 ? (
                <View>
                  <Text style={styles.sectionTitle}>Relations ({view.edges.length})</Text>
                  {view.edges.map((edge) => (
                    <Text key={edge.id} style={styles.edgeLine}>
                      {nameById.get(edge.sourceId) || edge.sourceId} —[{edge.type}]→{' '}
                      {nameById.get(edge.targetId) || edge.targetId}
                      {edge.description ? ` : ${edge.description}` : ''}
                    </Text>
                  ))}
                </View>
              ) : null}
            </View>
          )}

          <GhostButton
            title={reindexing ? 'Reindexation…' : 'Reindexer le graphe'}
            onPress={confirmReindex}
            disabled={reindexing || indexing}
          />
        </View>
      )}
    </ScrollView>
  )
}

const styles = StyleSheet.create({
  flex: { flex: 1 },
  content: { padding: 16, paddingBottom: 32 },
  headerRow: { flexDirection: 'row', justifyContent: 'space-between', alignItems: 'flex-start', gap: 10 },
  headerText: { flex: 1 },
  heading: { fontSize: 20, fontWeight: '800', color: colors.ink },
  subheading: { color: colors.muted, fontSize: 13, marginTop: 4, lineHeight: 19 },
  note: {
    backgroundColor: colors.surface2,
    color: colors.muted,
    borderRadius: 10,
    padding: 10,
    fontSize: 13,
    marginBottom: 12,
  },
  noteDanger: {
    backgroundColor: colors.warningSoft,
    color: '#6e4a05',
    borderRadius: 10,
    padding: 10,
    fontSize: 13,
    marginBottom: 12,
  },
  progressBox: {
    flexDirection: 'row',
    gap: 12,
    alignItems: 'center',
    backgroundColor: colors.progressSoft,
    borderWidth: 1,
    borderColor: '#c4dcef',
    borderRadius: 12,
    padding: 14,
  },
  progressText: { flex: 1 },
  progressTitle: { fontWeight: '800', color: '#1c4a72' },
  progressHint: { color: '#3c678c', fontSize: 13, marginTop: 3, lineHeight: 18 },
  emptyButton: { marginTop: 12 },
  chipsRow: { flexDirection: 'row', flexWrap: 'wrap', gap: 8, marginVertical: 12 },
  chip: {
    backgroundColor: colors.surface2,
    borderWidth: 1,
    borderColor: colors.line,
    borderRadius: 10,
    paddingHorizontal: 10,
    paddingVertical: 8,
  },
  chipTitle: { fontWeight: '700', color: colors.ink, fontSize: 13 },
  chipHint: { fontSize: 11, color: colors.muted },
  viewHead: {
    flexDirection: 'row',
    justifyContent: 'space-between',
    alignItems: 'center',
    marginTop: 14,
  },
  viewHeadText: { color: colors.muted, fontSize: 13 },
  sectionTitle: { fontSize: 16, fontWeight: '800', color: colors.ink, marginTop: 16, marginBottom: 8 },
  nodeCard: {
    backgroundColor: colors.surface,
    borderWidth: 1,
    borderColor: colors.line,
    borderRadius: 12,
    padding: 11,
    marginBottom: 8,
  },
  nodeCardSelected: { borderColor: colors.accent, backgroundColor: '#fffaf0' },
  nodeName: { fontWeight: '700', color: colors.ink, fontSize: 14 },
  nodeMeta: { color: colors.muted, fontSize: 12, marginTop: 2 },
  detailsCard: {
    backgroundColor: colors.surface2,
    borderWidth: 1,
    borderColor: colors.line,
    borderRadius: 14,
    padding: 14,
    marginTop: 12,
    gap: 8,
  },
  detailsTitle: { fontSize: 17, fontWeight: '800', color: colors.ink },
  detailsDescription: { color: colors.muted, fontSize: 13, lineHeight: 19 },
  detailsAliases: { color: colors.muted, fontSize: 12 },
  depthLabel: { fontSize: 12, fontWeight: '700', color: colors.muted },
  modeRow: { flexDirection: 'row', gap: 6 },
  modeOption: {
    borderRadius: 999,
    paddingHorizontal: 12,
    paddingVertical: 6,
    backgroundColor: colors.surface,
    borderWidth: 1,
    borderColor: colors.line,
  },
  modeOptionActive: { backgroundColor: colors.primary, borderColor: colors.primary },
  modeOptionText: { fontSize: 12, fontWeight: '700', color: colors.muted },
  modeOptionTextActive: { color: '#fff' },
  hint: { color: colors.muted, fontSize: 13, marginTop: 10 },
  edgeLine: {
    fontSize: 12,
    color: colors.ink,
    backgroundColor: colors.surface,
    borderWidth: 1,
    borderColor: colors.line,
    borderRadius: 8,
    padding: 8,
    marginBottom: 6,
    overflow: 'hidden',
  },
})
