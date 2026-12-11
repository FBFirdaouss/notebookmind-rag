import React, { useCallback, useEffect, useRef, useState } from 'react'
import {
  ActivityIndicator,
  Alert,
  FlatList,
  Pressable,
  RefreshControl,
  StyleSheet,
  Text,
  View,
} from 'react-native'
import * as DocumentPicker from 'expo-document-picker'
import { documentsApi } from '../api/services'
import { isApiError } from '../api/client'
import { colors } from '../theme'
import { Badge, EmptyState, ErrorBanner, GhostButton, LoadingView, PrimaryButton } from '../components/ui'
import {
  documentStatusLabel,
  formatBytes,
  formatRelative,
  pageLabel,
  statusTone,
} from '../utils/format'

const MAX_BYTES = 15 * 1024 * 1024
const PROCESSING_STATUSES = new Set([
  'UPLOADED',
  'VALIDATING',
  'EXTRACTING',
  'CHUNKING',
  'CHUNKED',
  'EMBEDDING',
  'INDEXING_VECTORS',
  'EXTRACTING_GRAPH',
])

function hasProcessing(documents) {
  return documents.some((document) => PROCESSING_STATUSES.has(document.status))
}

function fileGlyph(mimeType) {
  if (mimeType?.includes('pdf')) return 'PDF'
  if (mimeType?.includes('word') || mimeType?.includes('document')) return 'DOCX'
  return 'DOC'
}

export default function DocumentsTab({ notebook, onNotebookChanged }) {
  const [documents, setDocuments] = useState([])
  const [loading, setLoading] = useState(true)
  const [refreshing, setRefreshing] = useState(false)
  const [error, setError] = useState(null)
  const [uploading, setUploading] = useState(false)
  const hadProcessing = useRef(false)
  const changedRef = useRef(onNotebookChanged)
  changedRef.current = onNotebookChanged

  const load = useCallback(
    async ({ silent = false } = {}) => {
      if (!silent) setError(null)
      try {
        const result = (await documentsApi.list(notebook.id)) || []
        setDocuments(result)
        const stillProcessing = hasProcessing(result)
        if (hadProcessing.current && !stillProcessing) {
          changedRef.current?.()
        }
        hadProcessing.current = stillProcessing
        return result
      } catch (caught) {
        if (!silent) {
          setError(isApiError(caught) ? caught : { message: 'Chargement impossible.' })
        }
        return []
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

  const processing = hasProcessing(documents)
  useEffect(() => {
    if (!processing) return undefined
    const id = setInterval(() => load({ silent: true }), 1500)
    return () => clearInterval(id)
  }, [processing, load])

  const quotaFull = (notebook.documentCount || 0) >= (notebook.documentLimit || 4)

  const pickAndUpload = async () => {
    setError(null)
    let result
    try {
      result = await DocumentPicker.getDocumentAsync({
        type: [
          'application/pdf',
          'application/vnd.openxmlformats-officedocument.wordprocessingml.document',
        ],
        copyToCacheDirectory: true,
        multiple: false,
      })
    } catch {
      setError({ message: 'Ouverture du selecteur de fichiers impossible.' })
      return
    }
    const asset = result?.canceled ? null : result?.assets?.[0]
    if (!asset) {
      return
    }
    const fileName = asset.name || 'document.pdf'
    const extension = fileName.slice(fileName.lastIndexOf('.')).toLowerCase()
    if (!['.pdf', '.docx'].includes(extension)) {
      setError({ message: 'Seuls les fichiers PDF et DOCX sont acceptes.' })
      return
    }
    if (asset.size && asset.size > MAX_BYTES) {
      setError({ message: 'Le fichier depasse la limite de 15 Mo.' })
      return
    }
    if (quotaFull) {
      setError({ message: 'Ce notebook a atteint sa limite de 4 documents.' })
      return
    }
    const file = {
      uri: asset.uri,
      name: fileName,
      type:
        asset.mimeType ||
        (extension === '.pdf'
          ? 'application/pdf'
          : 'application/vnd.openxmlformats-officedocument.wordprocessingml.document'),
    }
    setUploading(true)
    try {
      await documentsApi.upload(notebook.id, file)
      await load({ silent: true })
      changedRef.current?.()
    } catch (caught) {
      setError(isApiError(caught) ? caught : { message: 'Import impossible.' })
    } finally {
      setUploading(false)
    }
  }

  const confirmReindex = (document) => {
    Alert.alert('Reindexer ce document ?', document.filename, [
      { text: 'Annuler', style: 'cancel' },
      {
        text: 'Reindexer',
        onPress: async () => {
          try {
            const updated = await documentsApi.reindex(notebook.id, document.id)
            setDocuments((current) =>
              current.map((item) => (item.id === updated.id ? updated : item)),
            )
            hadProcessing.current = true
            changedRef.current?.()
          } catch (caught) {
            setError(isApiError(caught) ? caught : { message: 'Reindexation impossible.' })
          }
        },
      },
    ])
  }

  const confirmDelete = (document) => {
    Alert.alert(
      'Supprimer ce document ?',
      `« ${document.filename} » sera supprime avec ses chunks, ses vecteurs et ses preuves dans le graphe.`,
      [
        { text: 'Annuler', style: 'cancel' },
        {
          text: 'Supprimer',
          style: 'destructive',
          onPress: async () => {
            try {
              await documentsApi.remove(notebook.id, document.id)
              setDocuments((current) => current.filter((item) => item.id !== document.id))
              changedRef.current?.()
            } catch (caught) {
              setError(isApiError(caught) ? caught : { message: 'Suppression impossible.' })
            }
          },
        },
      ],
    )
  }

  if (loading) {
    return <LoadingView label="Chargement des documents…" />
  }

  return (
    <View style={styles.flex}>
      <FlatList
        contentContainerStyle={styles.content}
        data={documents}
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
            <Text style={styles.heading}>Documents</Text>
            <Text style={styles.subheading}>
              {notebook.documentCount || 0} sur {notebook.documentLimit || 4} places utilisees.
              Les fichiers sont extraits, decoupes puis indexes.
            </Text>
            <ErrorBanner title="Import documentaire" error={error} />
            {quotaFull ? (
              <View style={styles.note}>
                <Badge tone="warning" label="Quota atteint" />
                <Text style={styles.noteText}>
                  Supprimez un document pour liberer une place.
                </Text>
              </View>
            ) : null}
            <PrimaryButton
              title={uploading ? 'Import en cours…' : 'Importer un PDF ou DOCX'}
              onPress={pickAndUpload}
              loading={uploading}
              disabled={quotaFull}
            />
            {documents.length === 0 ? (
              <EmptyState
                icon="▥"
                title="Aucun document"
                description="Importez un cours pour lancer l’extraction, les embeddings et l’indexation Chroma."
              />
            ) : null}
          </View>
        }
        renderItem={({ item }) => {
          const isProcessing = PROCESSING_STATUSES.has(item.status)
          const canReindex =
            !isProcessing && ['READY', 'FAILED', 'REINDEX_REQUIRED', 'CHUNKED'].includes(item.status)
          return (
            <View style={styles.row}>
              <View
                style={[
                  styles.glyph,
                  item.mimeType?.includes('pdf') ? styles.glyphPdf : styles.glyphDocx,
                ]}
              >
                <Text style={styles.glyphText}>{fileGlyph(item.mimeType)}</Text>
              </View>
              <View style={styles.rowMain}>
                <Text style={styles.fileName} numberOfLines={2}>
                  {item.filename}
                </Text>
                <View style={styles.metaRow}>
                  <Badge tone={statusTone(item.status)} label={documentStatusLabel(item.status)} />
                  {isProcessing ? (
                    <ActivityIndicator size="small" color={colors.progress} />
                  ) : null}
                </View>
                <Text style={styles.meta}>
                  {formatBytes(item.sizeBytes)} ·{' '}
                  {item.pageCount > 0 ? pageLabel(item.pageCount, item.pageCount) : 'DOCX'} ·{' '}
                  {item.chunkCount} chunks · MAJ {formatRelative(item.updatedAt)}
                </Text>
                {item.status === 'FAILED' && (item.errorMessage || item.errorCode) ? (
                  <Text style={styles.docError}>
                    {item.errorCode || 'INGESTION_FAILED'} :{' '}
                    {item.errorMessage || 'Le traitement a echoue.'}
                  </Text>
                ) : null}
              </View>
              <View style={styles.rowActions}>
                {canReindex ? (
                  <GhostButton title="Reindexer" onPress={() => confirmReindex(item)} />
                ) : null}
                <GhostButton
                  title="Supprimer"
                  danger
                  disabled={isProcessing}
                  onPress={() => confirmDelete(item)}
                />
              </View>
            </View>
          )
        }}
      />
    </View>
  )
}

const styles = StyleSheet.create({
  flex: { flex: 1 },
  content: { padding: 16, paddingBottom: 32 },
  heading: { fontSize: 20, fontWeight: '800', color: colors.ink },
  subheading: { color: colors.muted, fontSize: 13, marginTop: 4, marginBottom: 12, lineHeight: 19 },
  note: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: 8,
    backgroundColor: colors.warningSoft,
    borderRadius: 10,
    padding: 10,
    marginBottom: 12,
  },
  noteText: { flex: 1, color: '#6e4a05', fontSize: 13 },
  row: {
    flexDirection: 'row',
    gap: 12,
    backgroundColor: colors.surface,
    borderWidth: 1,
    borderColor: colors.line,
    borderRadius: 14,
    padding: 12,
    marginTop: 10,
  },
  glyph: {
    width: 46,
    height: 54,
    borderRadius: 8,
    alignItems: 'center',
    justifyContent: 'center',
  },
  glyphPdf: { backgroundColor: colors.danger },
  glyphDocx: { backgroundColor: '#2f5fa8' },
  glyphText: { color: '#fff', fontSize: 10, fontWeight: '800' },
  rowMain: { flex: 1, minWidth: 0 },
  fileName: { fontSize: 14, fontWeight: '700', color: colors.ink },
  metaRow: { flexDirection: 'row', alignItems: 'center', gap: 6, marginTop: 5 },
  meta: { fontSize: 11, color: colors.muted, marginTop: 5 },
  docError: {
    fontSize: 12,
    color: colors.danger,
    backgroundColor: colors.dangerSoft,
    borderRadius: 8,
    padding: 6,
    marginTop: 6,
  },
  rowActions: { justifyContent: 'center' },
})
