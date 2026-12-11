import { useState } from 'react'
import { Link, useNavigate } from 'react-router-dom'
import { useAuth } from '../../auth/AuthContext.jsx'
import { isApiError } from '../../api/client.js'
import ErrorBanner from '../../components/ui/ErrorBanner.jsx'
import AuthShell from './AuthShell.jsx'

const EMAIL_PATTERN = /^[^\s@]+@[^\s@]+\.[^\s@]+$/

function validate(form) {
  const errors = {}
  if (form.displayName.trim().length < 2 || form.displayName.trim().length > 80) {
    errors.displayName = 'Le nom doit contenir entre 2 et 80 caracteres.'
  }
  if (!EMAIL_PATTERN.test(form.email.trim())) {
    errors.email = 'Format d’email invalide.'
  }
  if (form.password.length < 10 || form.password.length > 128) {
    errors.password = 'Le mot de passe doit contenir entre 10 et 128 caracteres.'
  } else if (!/[A-Za-z]/.test(form.password) || !/\d/.test(form.password)) {
    errors.password = 'Le mot de passe doit contenir au moins une lettre et un chiffre.'
  }
  if (form.confirmPassword !== form.password) {
    errors.confirmPassword = 'Les mots de passe ne correspondent pas.'
  }
  return errors
}

export default function RegisterPage() {
  const { register } = useAuth()
  const navigate = useNavigate()
  const [form, setForm] = useState({
    displayName: '',
    email: '',
    password: '',
    confirmPassword: '',
  })
  const [fieldErrors, setFieldErrors] = useState({})
  const [error, setError] = useState(null)
  const [busy, setBusy] = useState(false)

  const update = (field) => (event) =>
    setForm((current) => ({ ...current, [field]: event.target.value }))

  const handleSubmit = async (event) => {
    event.preventDefault()
    setError(null)
    const errors = validate(form)
    setFieldErrors(errors)
    if (Object.keys(errors).length > 0) {
      return
    }
    setBusy(true)
    try {
      await register({
        displayName: form.displayName.trim(),
        email: form.email.trim(),
        password: form.password,
      })
      navigate('/', { replace: true })
    } catch (caught) {
      if (isApiError(caught)) {
        const violations = {}
        caught.violations.forEach((violation) => {
          if (violation.field) {
            violations[violation.field] = violation.message
          }
        })
        setFieldErrors(violations)
        setError(caught)
      } else {
        setError({ message: 'Inscription impossible. Reessayez.' })
      }
    } finally {
      setBusy(false)
    }
  }

  return (
    <AuthShell>
      <header className="auth-card-header">
        <p className="eyebrow">Premiere visite</p>
        <h2>Creer un compte</h2>
        <p>Vos notebooks restent prives et isoles par compte.</p>
      </header>

      {error ? (
        <ErrorBanner
          title="Inscription impossible"
          message={error.message}
          violations={error.violations}
          traceId={error.traceId}
        />
      ) : null}

      <form className="form" onSubmit={handleSubmit} noValidate>
        <label className={`field ${fieldErrors.displayName ? 'invalid' : ''}`}>
          <span>Nom affiche</span>
          <input
            type="text"
            autoComplete="name"
            value={form.displayName}
            onChange={update('displayName')}
            placeholder="Marie Curie"
            required
          />
          {fieldErrors.displayName ? (
            <small className="field-error">{fieldErrors.displayName}</small>
          ) : null}
        </label>
        <label className={`field ${fieldErrors.email ? 'invalid' : ''}`}>
          <span>Email</span>
          <input
            type="email"
            autoComplete="email"
            value={form.email}
            onChange={update('email')}
            placeholder="vous@universite.fr"
            required
          />
          {fieldErrors.email ? (
            <small className="field-error">{fieldErrors.email}</small>
          ) : null}
        </label>
        <label className={`field ${fieldErrors.password ? 'invalid' : ''}`}>
          <span>Mot de passe</span>
          <input
            type="password"
            autoComplete="new-password"
            value={form.password}
            onChange={update('password')}
            placeholder="10 caracteres minimum"
            required
          />
          <small className={fieldErrors.password ? 'field-error' : 'field-hint'}>
            {fieldErrors.password || 'Au moins une lettre et un chiffre.'}
          </small>
        </label>
        <label className={`field ${fieldErrors.confirmPassword ? 'invalid' : ''}`}>
          <span>Confirmer le mot de passe</span>
          <input
            type="password"
            autoComplete="new-password"
            value={form.confirmPassword}
            onChange={update('confirmPassword')}
            placeholder="••••••••••"
            required
          />
          {fieldErrors.confirmPassword ? (
            <small className="field-error">{fieldErrors.confirmPassword}</small>
          ) : null}
        </label>
        <button type="submit" className="button primary block" disabled={busy}>
          {busy ? 'Creation…' : 'Creer mon compte'}
        </button>
      </form>

      <p className="auth-switch">
        Deja inscrit ? <Link to="/login">Se connecter</Link>
      </p>
    </AuthShell>
  )
}
