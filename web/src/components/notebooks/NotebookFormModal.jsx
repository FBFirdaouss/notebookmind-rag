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
      setLocalError('Title is required.')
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
      title={mode === 'edit' ? 'Edit notebook' : 'New notebook'}
      description={
        mode === 'edit'
          ? 'Title and description can be changed at any time.'
          : 'A notebook groups up to 4 documents and their conversations.'
      }
      onClose={busy ? undefined : onClose}
      footer={
        <>
          <button type="button" className="button ghost" onClick={onClose} disabled={busy}>
            Cancel
          </button>
          <button
            type="submit"
            form="notebook-form"
            className="button primary"
            disabled={busy}
          >
            {busy ? 'Saving…' : mode === 'edit' ? 'Save' : 'Create'}
          </button>
        </>
      }
    >
      {error ? (
        <ErrorBanner
          title="Could not save"
          message={error.message}
          violations={error.violations}
          traceId={error.traceId}
        />
      ) : null}
      {localError ? <ErrorBanner title="Invalid field" message={localError} /> : null}

      <form id="notebook-form" className="form" onSubmit={handleSubmit}>
        <label className={`field ${fieldErrors.title ? 'invalid' : ''}`}>
          <span>Title</span>
          <input
            type="text"
            value={title}
            onChange={(event) => setTitle(event.target.value)}
            placeholder="Networks and protocols"
            maxLength={120}
            autoFocus
            required
          />
          {fieldErrors.title ? (
            <small className="field-error">{fieldErrors.title}</small>
          ) : null}
        </label>
        <label className={`field ${fieldErrors.description ? 'invalid' : ''}`}>
          <span>Description <em>optional</em></span>
          <textarea
            value={description}
            onChange={(event) => setDescription(event.target.value)}
            placeholder="TCP/IP chapter, exercises and course notes."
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
