import { Navigate, Outlet, useLocation } from 'react-router-dom'
import { useAuth } from './AuthContext.jsx'
import { PageLoader } from '../components/ui/Spinner.jsx'

export function ProtectedRoute() {
  const { status } = useAuth()
  const location = useLocation()

  if (status === 'loading') {
    return <PageLoader label="Ouverture de votre espace…" />
  }
  if (status !== 'authenticated') {
    return <Navigate to="/login" replace state={{ from: location }} />
  }
  return <Outlet />
}

export function PublicOnlyRoute() {
  const { status } = useAuth()

  if (status === 'loading') {
    return <PageLoader label="Verification de la session…" />
  }
  if (status === 'authenticated') {
    return <Navigate to="/" replace />
  }
  return <Outlet />
}
