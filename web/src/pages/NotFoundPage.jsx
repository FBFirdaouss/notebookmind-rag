import { Link } from 'react-router-dom'
import EmptyState from '../components/ui/EmptyState.jsx'

export default function NotFoundPage() {
  return (
    <div className="page">
      <EmptyState
        icon="404"
        title="Page introuvable"
        description="Le lien est incorrect ou la page a ete deplacee."
        action={
          <Link className="button primary" to="/">
            Revenir a mes notebooks
          </Link>
        }
      />
    </div>
  )
}
