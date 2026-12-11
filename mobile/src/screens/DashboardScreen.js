import React, { useCallback, useEffect, useMemo, useState } from 'react'
import {
  Alert,
  FlatList,
  Pressable,
  RefreshControl,
  StyleSheet,
  Text,
  View,
} from 'react-native'
import { notebooksApi } from '../api/services'
import { isApiError } from '../api/client'
import { colors } from '../theme'
import {
  Badge,
  EmptyState,
  ErrorBanner,
  Field,
  GhostButton,
  LoadingView,
  PrimaryButton,
} from '../components/ui'
import { formatRelative, graphStatusLabel, statusTone, truncate } from '../utils/format'

export default function DashboardScreen({ user, onLogout, onOpenNotebook }) {
  const [notebooks, setNotebooks] = useState([])
  const [loading, setLoading] = useState(true)
  const [refreshing, setRefreshing] = useState(false)
  const [error, setError] = useState(null)
  const [showForm, setShowForm] = useState(false)
  const [editingId, setEditingId] = useState(null)
  const [title, setTitle] = useState('')
  const [description, setDescription] = useState('')
  const [saving, setSaving] = useState(false)
  const [formError, setFormError] = useState(null)

  const load = useCallback(async () => {
    setError(null)
    try {
      const page = await notebooksApi.list({ page: 0, size: 50 })
      setNotebooks(page.content || [])
    } catch (caught) {
      setError(isApiError(caught) ? caught : { message: 'Chargement impossible.' })
    } finally {
      setLoading(false)
      setRefreshing(false)
    }
  }, [])

  useEffect(() => {
    load()
  }, [load])

  const summary = useMemo(() => {
    const documents = notebooks.reduce((total, n) => total + (n.documentCount || 0), 0)
    const totalSlots = notebooks.reduce((total, n) => total + (n.documentLimit || 4), 0)
    const remaining = totalSlots - documents
    const graphsReady = notebooks.filter((n) => n.graphStatus === 'INDEXED').length
    return { documents, totalSlots, remaining, graphsReady }
  }, [notebooks])

  const resetForm = () => {
    setEditingId(null)
    setTitle('')
    setDescription('')
    setFormError(null)
    setShowForm(false)
  }

  const startEdit = (notebook) => {
    setEditingId(notebook.id)
    setTitle(notebook.title || '')
    setDescription(notebook.description || '')
    setFormError(null)
    setShowForm(true)
  }

  const submitForm = async () => {
    if (!title.trim()) {
      setFormError({ message: 'Le titre est obligatoire.' })
      return
    }
    setSaving(true)
    setFormError(null)
    try {
      const payload = {
        title: title.trim(),
        description: description.trim() ? description.trim() : null,
      }
      if (editingId) {
        const updated = await notebooksApi.update(editingId, payload)
        setNotebooks((current) =>
          current.map((n) => (n.id === updated.id ? updated : n)),
        )
        resetForm()
      } else {
        const created = await notebooksApi.create(payload)
        resetForm()
        onOpenNotebook(created.id)
      }
    } catch (caught) {
      setFormError(
        isApiError(caught) ? caught : { message: 'Enregistrement impossible.' },
      )
    } finally {
      setSaving(false)
    }
  }

  const confirmDelete = (notebook) => {
    Alert.alert(
      'Supprimer ce notebook ?',
      `« ${notebook.title} » et tout son contenu seront definitivement supprimes.`,
      [
        { text: 'Annuler', style: 'cancel' },
        {
          text: 'Supprimer',
          style: 'destructive',
          onPress: async () => {
            try {
              await notebooksApi.remove(notebook.id)
              setNotebooks((current) => current.filter((n) => n.id !== notebook.id))
            } catch (caught) {
              setError(
                isApiError(caught) ? caught : { message: 'Suppression impossible.' },
              )
            }
          },
        },
      ],
    )
  }

  if (loading && notebooks.length === 0) {
    return <LoadingView label="Chargement de vos notebooks…" />
  }

  return (
    <View style={styles.screen}>
      <FlatList
        contentContainerStyle={styles.listContent}
        data={notebooks}
        keyExtractor={(item) => item.id}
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
        ListHeaderComponent={
          <View>
            <View style={styles.headerRow}>
              <View style={styles.headerText}>
                <Text style={styles.eyebrow}>Espace de travail</Text>
                <Text style={styles.title}>
                  Bonjour {user?.displayName?.split(' ')[0] || ''}
                </Text>
                <Text style={styles.subtitle}>
                  {user?.email} · vos cours et vos conversations.
                </Text>
              </View>
              <GhostButton title="Deconnexion" onPress={onLogout} />
            </View>

            <ErrorBanner title="Chargement impossible" error={error} />

            <View style={styles.summaryRow}>
              <View style={styles.summaryCard}>
                <Text style={styles.summaryLabel}>Notebooks</Text>
                <Text style={styles.summaryValue}>{notebooks.length}</Text>
              </View>
              <View style={styles.summaryCard}>
                <Text style={styles.summaryLabel}>Documents</Text>
                <Text style={styles.summaryValue}>{summary.documents}</Text>
              </View>
              <View style={styles.summaryCard}>
                <Text style={styles.summaryLabel}>Places restantes</Text>
                <Text style={styles.summaryValue}>{summary.remaining}</Text>
                <Text style={styles.summaryHint}>sur {summary.totalSlots}</Text>
              </View>
              <View style={styles.summaryCard}>
                <Text style={styles.summaryLabel}>Graphes prets</Text>
                <Text style={styles.summaryValue}>{summary.graphsReady}</Text>
              </View>
            </View>

            {showForm ? (
              <View style={styles.formCard}>
                <ErrorBanner title="Enregistrement impossible" error={formError} />
                <Field
                  label="Titre"
                  value={title}
                  onChangeText={setTitle}
                  placeholder="Reseaux et protocoles"
                  maxLength={120}
                  editable={!saving}
                />
                <Field
                  label="Description (optionnelle)"
                  value={description}
                  onChangeText={setDescription}
                  placeholder="Chapitre TCP/IP, exercices…"
                  maxLength={2000}
                  multiline
                  numberOfLines={3}
                  editable={!saving}
                />
                <PrimaryButton
                  title={
                    saving
                      ? 'Enregistrement…'
                      : editingId
                        ? 'Enregistrer'
                        : 'Creer le notebook'
                  }
                  onPress={submitForm}
                  loading={saving}
                />
                <GhostButton title="Annuler" onPress={resetForm} disabled={saving} />
              </View>
            ) : (
              <PrimaryButton
                title="+ Nouveau notebook"
                onPress={() => {
                  resetForm()
                  setShowForm(true)
                }}
              />
            )}

            {notebooks.length === 0 ? (
              <EmptyState
                icon="▤"
                title="Aucun notebook pour l’instant"
                description="Creez un notebook, importez jusqu’a quatre documents PDF ou DOCX, puis interrogez-les."
              />
            ) : (
              <Text style={styles.sectionTitle}>Mes notebooks</Text>
            )}
          </View>
        }
        renderItem={({ item }) => {
          const used = item.documentCount || 0
          const limit = item.documentLimit || 4
          const ratio = limit > 0 ? Math.min(1, used / limit) : 0
          return (
            <Pressable
              style={({ pressed }) => [styles.card, pressed ? styles.cardPressed : null]}
              onPress={() => onOpenNotebook(item.id)}
              accessibilityRole="button"
            >
              <View style={styles.cardTop}>
                <Badge tone={statusTone(item.graphStatus)} label={graphStatusLabel(item.graphStatus)} />
                <Text style={styles.cardTime}>Modifie {formatRelative(item.updatedAt)}</Text>
              </View>
              <Text style={styles.cardTitle}>{item.title}</Text>
              <Text style={styles.cardDescription} numberOfLines={2}>
                {item.description
                  ? truncate(item.description, 140)
                  : 'Aucune description pour ce notebook.'}
              </Text>
              <View style={styles.quotaLabelRow}>
                <Text style={styles.quotaLabel}>Documents</Text>
                <Text style={styles.quotaValue}>
                  {used}/{limit}
                </Text>
              </View>
              <View style={styles.quotaTrack}>
                <View style={[styles.quotaFill, { width: `${ratio * 100}%` }]} />
              </View>
              <View style={styles.cardActions}>
                <GhostButton title="Modifier" onPress={() => startEdit(item)} />
                <GhostButton title="Supprimer" danger onPress={() => confirmDelete(item)} />
              </View>
            </Pressable>
          )
        }}
        ListEmptyComponent={null}
      />
    </View>
  )
}

const styles = StyleSheet.create({
  screen: { flex: 1, backgroundColor: colors.bg },
  listContent: { padding: 16, paddingBottom: 32 },
  headerRow: {
    flexDirection: 'row',
    justifyContent: 'space-between',
    alignItems: 'flex-start',
    marginBottom: 8,
  },
  headerText: { flex: 1 },
  eyebrow: {
    color: colors.warning,
    fontWeight: '800',
    letterSpacing: 1.4,
    fontSize: 11,
    textTransform: 'uppercase',
    marginBottom: 4,
  },
  title: { fontSize: 26, fontWeight: '800', color: colors.ink },
  subtitle: { color: colors.muted, fontSize: 13, marginTop: 4 },
  summaryRow: { flexDirection: 'row', flexWrap: 'wrap', gap: 8, marginVertical: 14 },
  summaryCard: {
    flexBasis: '47%',
    flexGrow: 1,
    backgroundColor: colors.surface,
    borderWidth: 1,
    borderColor: colors.line,
    borderRadius: 12,
    padding: 12,
  },
  summaryLabel: {
    fontSize: 11,
    fontWeight: '700',
    textTransform: 'uppercase',
    letterSpacing: 0.6,
    color: colors.muted,
  },
  summaryValue: { fontSize: 24, fontWeight: '800', color: colors.primary, marginTop: 2 },
  summaryHint: { fontSize: 11, color: colors.muted },
  formCard: {
    backgroundColor: colors.surface,
    borderWidth: 1,
    borderColor: colors.line,
    borderRadius: 14,
    padding: 14,
    marginBottom: 14,
  },
  sectionTitle: {
    fontSize: 17,
    fontWeight: '800',
    color: colors.ink,
    marginTop: 18,
    marginBottom: 4,
  },
  card: {
    backgroundColor: colors.surface,
    borderWidth: 1,
    borderColor: colors.line,
    borderRadius: 16,
    padding: 14,
    marginTop: 10,
  },
  cardPressed: { opacity: 0.75 },
  cardTop: {
    flexDirection: 'row',
    justifyContent: 'space-between',
    alignItems: 'center',
    marginBottom: 8,
  },
  cardTime: { fontSize: 11, color: colors.muted },
  cardTitle: { fontSize: 18, fontWeight: '800', color: colors.ink, marginBottom: 4 },
  cardDescription: { color: colors.muted, fontSize: 13, lineHeight: 18, marginBottom: 10 },
  quotaLabelRow: { flexDirection: 'row', justifyContent: 'space-between', marginBottom: 4 },
  quotaLabel: { fontSize: 12, color: colors.muted },
  quotaValue: { fontSize: 12, fontWeight: '700', color: colors.ink },
  quotaTrack: {
    height: 6,
    borderRadius: 999,
    backgroundColor: colors.surface2,
    overflow: 'hidden',
  },
  quotaFill: { height: '100%', borderRadius: 999, backgroundColor: colors.primary },
  cardActions: {
    flexDirection: 'row',
    justifyContent: 'flex-end',
    gap: 4,
    marginTop: 6,
  },
})
