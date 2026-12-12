import React, { useCallback, useEffect, useState } from 'react'
import { Alert, Pressable, ScrollView, StyleSheet, Text, View } from 'react-native'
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
import DocumentsTab from './DocumentsTab'
import ChatTab from './ChatTab'
import GraphTab from './GraphTab'
import CompareTab from './CompareTab'
import { formatRelative, graphStatusLabel, statusTone } from '../utils/format'

const TABS = [
  { id: 'documents', label: 'Documents' },
  { id: 'chat', label: 'Chat' },
  { id: 'graph', label: 'Graph' },
  { id: 'compare', label: 'Comparison' },
]

export default function NotebookScreen({ notebookId, onBack }) {
  const [notebook, setNotebook] = useState(null)
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState(null)
  const [notFound, setNotFound] = useState(false)
  const [activeTab, setActiveTab] = useState('documents')
  const [editing, setEditing] = useState(false)
  const [title, setTitle] = useState('')
  const [description, setDescription] = useState('')
  const [saving, setSaving] = useState(false)
  const [formError, setFormError] = useState(null)

  const load = useCallback(
    async ({ silent = false } = {}) => {
      if (!silent) {
        setLoading(true)
        setError(null)
      }
      try {
        const data = await notebooksApi.get(notebookId)
        let stats = null
        try {
          stats = await notebooksApi.stats(notebookId)
        } catch {
          stats = null
        }
        setNotebook(stats ? { ...data, ...stats } : data)
        setNotFound(false)
      } catch (caught) {
        if (isApiError(caught) && caught.status === 404) {
          setNotebook(null)
          setNotFound(true)
        } else if (!silent) {
          setError(isApiError(caught) ? caught : { message: 'Could not load.' })
        }
      } finally {
        if (!silent) setLoading(false)
      }
    },
    [notebookId],
  )

  useEffect(() => {
    load()
  }, [load])

  const refreshNotebook = useCallback(() => load({ silent: true }), [load])

  const startEdit = () => {
    setTitle(notebook.title || '')
    setDescription(notebook.description || '')
    setFormError(null)
    setEditing(true)
  }

  const submitEdit = async () => {
    if (!title.trim()) {
      setFormError({ message: 'Title is required.' })
      return
    }
    setSaving(true)
    setFormError(null)
    try {
      const updated = await notebooksApi.update(notebook.id, {
        title: title.trim(),
        description: description.trim() ? description.trim() : null,
      })
      setNotebook((current) => ({ ...current, ...updated }))
      setEditing(false)
    } catch (caught) {
      setFormError(isApiError(caught) ? caught : { message: 'Could not save.' })
    } finally {
      setSaving(false)
    }
  }

  const confirmDelete = () => {
    Alert.alert(
      'Delete this notebook?',
      `« ${notebook.title} » et tout son contenu seront definitivement supprimes.`,
      [
        { text: 'Cancel', style: 'cancel' },
        {
          text: 'Delete',
          style: 'destructive',
          onPress: async () => {
            try {
              await notebooksApi.remove(notebook.id)
              onBack()
            } catch (caught) {
              setError(isApiError(caught) ? caught : { message: 'Could not delete.' })
            }
          },
        },
      ],
    )
  }

  if (loading && !notebook) {
    return <LoadingView label="Ouverture du notebook…" />
  }

  if (notFound) {
    return (
      <View style={styles.pad}>
        <EmptyState
          icon="∅"
          title="Notebook introuvable"
          description="This notebook does not exist or belongs to another account. Content is never shared between users."
        >
          <PrimaryButton title="Back to my notebooks" onPress={onBack} style={styles.emptyButton} />
        </EmptyState>
      </View>
    )
  }

  if (!notebook) {
    return (
      <View style={styles.pad}>
        <ErrorBanner title="Could not load" error={error} />
        <PrimaryButton title="Reessayer" onPress={() => load()} />
        <GhostButton title="Back to my notebooks" onPress={onBack} />
      </View>
    )
  }

  return (
    <View style={styles.flex}>
      <ScrollView contentContainerStyle={styles.headerPad} keyboardShouldPersistTaps="handled">
        <Pressable onPress={onBack} accessibilityRole="button">
          <Text style={styles.backLink}>← My notebooks</Text>
        </Pressable>

        <Text style={styles.title}>{notebook.title}</Text>
        {notebook.description ? <Text style={styles.description}>{notebook.description}</Text> : null}
        <View style={styles.metaRow}>
          <Badge tone={statusTone(notebook.graphStatus)} label={graphStatusLabel(notebook.graphStatus)} />
          <Text style={styles.meta}>
            {notebook.documentCount || 0} / {notebook.documentLimit || 4} documents · Updated{' '}
            {formatRelative(notebook.updatedAt)}
          </Text>
        </View>

        <ErrorBanner title="Notebook" error={error} />

        {editing ? (
          <View style={styles.formCard}>
            <ErrorBanner title="Could not save" error={formError} />
            <Field label="Title" value={title} onChangeText={setTitle} maxLength={120} editable={!saving} />
            <Field
              label="Description (optional)"
              value={description}
              onChangeText={setDescription}
              maxLength={2000}
              multiline
              numberOfLines={3}
              editable={!saving}
            />
            <PrimaryButton title={saving ? 'Enregistrement…' : 'Save'} onPress={submitEdit} loading={saving} />
            <GhostButton title="Cancel" onPress={() => setEditing(false)} disabled={saving} />
          </View>
        ) : (
          <View style={styles.actionsRow}>
            <GhostButton title="Edit" onPress={startEdit} />
            <GhostButton title="Delete" danger onPress={confirmDelete} />
          </View>
        )}
      </ScrollView>

      <View style={styles.tabsRow}>
        {TABS.map((tab) => (
          <Pressable
            key={tab.id}
            style={[styles.tab, activeTab === tab.id ? styles.tabActive : null]}
            onPress={() => setActiveTab(tab.id)}
            accessibilityRole="tab"
            accessibilityState={{ selected: activeTab === tab.id }}
          >
            <Text style={[styles.tabText, activeTab === tab.id ? styles.tabTextActive : null]}>
              {tab.label}
              {tab.id === 'documents'
                ? ` ${notebook.documentCount || 0}/${notebook.documentLimit || 4}`
                : ''}
            </Text>
          </Pressable>
        ))}
      </View>

      <View style={styles.flex}>
        {activeTab === 'documents' ? (
          <DocumentsTab notebook={notebook} onNotebookChanged={refreshNotebook} />
        ) : null}
        {activeTab === 'chat' ? <ChatTab notebook={notebook} /> : null}
        {activeTab === 'graph' ? (
          <GraphTab notebook={notebook} onNotebookChanged={refreshNotebook} />
        ) : null}
        {activeTab === 'compare' ? <CompareTab notebook={notebook} /> : null}
      </View>
    </View>
  )
}

const styles = StyleSheet.create({
  flex: { flex: 1 },
  pad: { flex: 1, padding: 16, backgroundColor: colors.bg },
  headerPad: { paddingHorizontal: 16, paddingTop: 14, paddingBottom: 4 },
  backLink: { color: colors.muted, fontSize: 13, fontWeight: '600', marginBottom: 8 },
  title: { fontSize: 24, fontWeight: '800', color: colors.ink },
  description: { color: colors.muted, fontSize: 13, marginTop: 4, lineHeight: 19 },
  metaRow: { flexDirection: 'row', alignItems: 'center', flexWrap: 'wrap', gap: 8, marginTop: 8, marginBottom: 6 },
  meta: { fontSize: 12, color: colors.muted },
  formCard: {
    backgroundColor: colors.surface,
    borderWidth: 1,
    borderColor: colors.line,
    borderRadius: 14,
    padding: 14,
    marginBottom: 10,
  },
  actionsRow: { flexDirection: 'row', justifyContent: 'flex-end', gap: 4 },
  emptyButton: { marginTop: 12 },
  tabsRow: {
    flexDirection: 'row',
    borderBottomWidth: 1,
    borderBottomColor: colors.line,
    backgroundColor: colors.surface,
    paddingHorizontal: 8,
  },
  tab: {
    paddingHorizontal: 10,
    paddingVertical: 11,
    borderBottomWidth: 2.5,
    borderBottomColor: 'transparent',
  },
  tabActive: { borderBottomColor: colors.primary },
  tabText: { fontSize: 13, fontWeight: '700', color: colors.muted },
  tabTextActive: { color: colors.primary },
})
