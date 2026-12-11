import { useState } from 'react'
import { Link, useLocation, useNavigate } from 'react-router-dom'
import { useAuth } from '../../auth/AuthContext.jsx'
import { isApiError } from '../../api/client.js'
import ErrorBanner from '../../components/ui/ErrorBanner.jsx'
import AuthShell from './AuthShell.jsx'

export default function LoginPage() {
  const { login } = useAuth()
  const navigate = useNavigate()
  const location = useLocation()
  const [form, setForm] = useState({ email: '', password: '' })
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState(null)

  const update = (field) => (event) =>
    setForm((current) => ({ ...current, [field]: event.target.value }))

  const handleSubmit = async (event) => {
    event.preventDefault()
    setError(null)
    if (!form.email.trim() || !form.password) {
      setError({ message: 'Renseignez votre email et votre mot de passe.' })
      return
    }
    setBusy(true)
    try {
      await login({ email: form.email.trim(), password: form.password })
      const destination = location.state?.from?.pathname || '/'
      navigate(destination, { replace: true })
    } catch (caught) {
      setError(
        isApiError(caught)
          ? caught
          : { message: 'Connexion impossible. Reessayez.' },
      )
    } finally {
      setBusy(false)
    }
  }

  return (
    <AuthShell>
      <header className="auth-card-header">
        <p className="eyebrow">Bon retour</p>
        <h2>Connexion</h2>
        <p>Retrouvez vos notebooks et vos conversations.</p>
      </header>

      {error ? (
        <ErrorBanner
          title="Connexion refusee"
          message={error.message}
          violations={error.violations}
          traceId={error.traceId}
        />
      ) : null}

      <form className="form" onSubmit={handleSubmit} noValidate>
        <label className="field">
          <span>Email</span>
          <input
            type="email"
            autoComplete="email"
            value={form.email}
            onChange={update('email')}
            placeholder="vous@universite.fr"
            required
          />
        </label>
        <label className="field">
          <span>Mot de passe</span>
          <input
            type="password"
            autoComplete="current-password"
            value={form.password}
            onChange={update('password')}
            placeholder="••••••••••"
            required
          />
        </label>
        <button type="submit" className="button primary block" disabled={busy}>
          {busy ? 'Connexion…' : 'Se connecter'}
        </button>
      </form>

      <p className="auth-switch">
        Pas encore de compte ? <Link to="/register">Creer un compte</Link>
      </p>
    </AuthShell>
  )
}
