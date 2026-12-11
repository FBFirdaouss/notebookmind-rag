import { useEffect, useState } from 'react'
import Modal from '../ui/Modal.jsx'
import ErrorBanner from '../ui/ErrorBanner.jsx'

export default function NotebookFormModal({
  open,
  mode = 'create',
  initial = null,
  busy = false,
  error = null,
  onSubmit,
  onClose,
}) {
  const [title, setTitle] = useState('')
  const [description, setDescription] = useState('')
  const [localError, setLocalError] = useState(null)

  useEffect(() => {
    if (open) {
      setTitle(initial?.title || '')
      setDescription(initial?.description || '')
      setLocalError(null)
    }
  }, [open, initial])

  const fieldErrors = {}
  ;(error?.violations || []).forEach((violation) => {
    if (violation.field) {
      fieldErrors[violation.field] = violation.message
    }
  })

  const handleSubmit = (event) => {
    event.preventDefault()
    if (!title.trim()) {
      setLocalError('Le titre est obligatoire.')
      return
    }
    setLocalError(null)
    onSubmit({
      title: title.trim(),
      description: description.trim() ? description.trim() : null,
    })
  }

  return (
    <Modal
      open={open}
      title={mode === 'edit' ? 'Modifier le notebook' : 'Nouveau notebook'}
      description={
        mode === 'edit'
          ? 'Le titre et la description sont modifiables a tout moment.'
          : 'Un notebook regroupe jusqu’a 4 documents et leurs conversations.'
      }
      onClose={busy ? undefined : onClose}
      footer={
        <>
          <button type="button" className="button ghost" onClick={onClose} disabled={busy}>
            Annuler
          </button>
          <button
            type="submit"
            form="notebook-form"
            className="button primary"
            disabled={busy}
          >
            {busy ? 'Enregistrement…' : mode === 'edit' ? 'Enregistrer' : 'Creer'}
          </button>
        </>
      }
    >
      {error ? (
        <ErrorBanner
          title="Enregistrement impossible"
          message={error.message}
          violations={error.violations}
          traceId={error.traceId}
        />
      ) : null}
      {localError ? <ErrorBanner title="Champ invalide" message={localError} /> : null}

      <form id="notebook-form" className="form" onSubmit={handleSubmit}>
        <label className={`field ${fieldErrors.title ? 'invalid' : ''}`}>
          <span>Titre</span>
          <input
            type="text"
            value={title}
            onChange={(event) => setTitle(event.target.value)}
            placeholder="Reseaux et protocoles"
            maxLength={120}
            autoFocus
            required
          />
          {fieldErrors.title ? (
            <small className="field-error">{fieldErrors.title}</small>
          ) : null}
        </label>
        <label className={`field ${fieldErrors.description ? 'invalid' : ''}`}>
          <span>Description <em>optionnelle</em></span>
          <textarea
            value={description}
            onChange={(event) => setDescription(event.target.value)}
            placeholder="Chapitre TCP/IP, exercices et notes de cours."
            rows={4}
            maxLength={2000}
          />
          <small className="field-hint">{description.length}/2000</small>
          {fieldErrors.description ? (
            <small className="field-error">{fieldErrors.description}</small>
          ) : null}
        </label>
      </form>
    </Modal>
  )
}
