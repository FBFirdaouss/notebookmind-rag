import { Link, NavLink, Outlet, useNavigate } from 'react-router-dom'
import { useAuth } from '../../auth/AuthContext.jsx'
import { LogoMark } from '../ui/LogoMark.jsx'

function initials(name) {
  if (!name) {
    return '?'
  }
  return name
    .split(/\s+/)
    .filter(Boolean)
    .slice(0, 2)
    .map((part) => part[0].toUpperCase())
    .join('')
}

export default function AppLayout() {
  const { user, logout } = useAuth()
  const navigate = useNavigate()

  const handleLogout = async () => {
    await logout()
    navigate('/login', { replace: true })
  }

  return (
    <div className="app-shell">
      <header className="app-header">
        <Link to="/" className="brand">
          <LogoMark />
          <span>NotebookMind</span>
        </Link>
        <nav className="main-nav" aria-label="Navigation principale">
          <NavLink to="/" end className={({ isActive }) => (isActive ? 'active' : '')}>
            Notebooks
          </NavLink>
        </nav>
        <div className="user-menu">
          <span className="user-avatar" aria-hidden="true">
            {initials(user?.displayName)}
          </span>
          <span className="user-identity">
            <strong>{user?.displayName}</strong>
            <small>{user?.email}</small>
          </span>
          <button type="button" className="button ghost small" onClick={handleLogout}>
            Se deconnecter
          </button>
        </div>
      </header>
      <main className="app-main">
        <Outlet />
      </main>
      <footer className="app-footer">
        <span>Reponses sourcees, citations verifiables, graphe de connaissances.</span>
        <span>NotebookMind — etape 9</span>
      </footer>
    </div>
  )
}
