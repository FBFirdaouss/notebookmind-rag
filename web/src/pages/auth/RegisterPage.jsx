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
    errors.displayName = 'The name must be between 2 and 80 characters.'
  }
  if (!EMAIL_PATTERN.test(form.email.trim())) {
    errors.email = 'Invalid email format.'
  }
  if (form.password.length < 10 || form.password.length > 128) {
    errors.password = 'The password must be between 10 and 128 characters.'
  } else if (!/[A-Za-z]/.test(form.password) || !/\d/.test(form.password)) {
    errors.password = 'The password must contain at least one letter and one digit.'
  }
  if (form.confirmPassword !== form.password) {
    errors.confirmPassword = 'Passwords do not match.'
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
        setError({ message: 'Registration failed. Please try again.' })
      }
    } finally {
      setBusy(false)
    }
  }

  return (
    <AuthShell>
      <header className="auth-card-header">
        <p className="eyebrow">First visit</p>
        <h2>Create an account</h2>
        <p>Your notebooks stay private and isolated per account.</p>
      </header>

      {error ? (
        <ErrorBanner
          title="Registration failed"
          message={error.message}
          violations={error.violations}
          traceId={error.traceId}
        />
      ) : null}

      <form className="form" onSubmit={handleSubmit} noValidate>
        <label className={`field ${fieldErrors.displayName ? 'invalid' : ''}`}>
          <span>Display name</span>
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
          <span>Password</span>
          <input
            type="password"
            autoComplete="new-password"
            value={form.password}
            onChange={update('password')}
            placeholder="10 characters minimum"
            required
          />
          <small className={fieldErrors.password ? 'field-error' : 'field-hint'}>
            {fieldErrors.password || 'At least one letter and one digit.'}
          </small>
        </label>
        <label className={`field ${fieldErrors.confirmPassword ? 'invalid' : ''}`}>
          <span>Confirm password</span>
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
          {busy ? 'Creating…' : 'Create my account'}
        </button>
      </form>

      <p className="auth-switch">
        Already registered? <Link to="/login">Sign in</Link>
      </p>
    </AuthShell>
  )
}
