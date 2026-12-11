import { Link } from 'react-router-dom'
import Badge from '../ui/Badge.jsx'
import {
  formatRelative,
  graphStatusLabel,
  statusTone,
  truncate,
} from '../../utils/format.js'

export default function NotebookCard({ notebook, onEdit, onDelete }) {
  const used = notebook.documentCount ?? 0
  const limit = notebook.documentLimit ?? 4
  const ratio = limit > 0 ? Math.min(1, used / limit) : 0

  return (
    <article className="notebook-card">
      <div className="notebook-card-top">
        <Badge tone={statusTone(notebook.graphStatus)}>
          {graphStatusLabel(notebook.graphStatus)}
        </Badge>
        <span className="notebook-card-time">
          Modifie {formatRelative(notebook.updatedAt)}
        </span>
      </div>

      <Link to={`/notebooks/${notebook.id}`} className="notebook-card-link">
        <h3>{notebook.title}</h3>
        <p className="notebook-card-description">
          {notebook.description
            ? truncate(notebook.description, 170)
            : 'Aucune description pour ce notebook.'}
        </p>
      </Link>

      <div className="quota">
        <div className="quota-label">
          <span>Documents</span>
          <strong>
            {used}/{limit}
          </strong>
        </div>
        <div className="quota-track" aria-hidden="true">
          <span style={{ width: `${ratio * 100}%` }} />
        </div>
      </div>

      <div className="notebook-card-actions">
        <Link className="button small" to={`/notebooks/${notebook.id}`}>
          Ouvrir
        </Link>
        <button type="button" className="button ghost small" onClick={() => onEdit(notebook)}>
          Modifier
        </button>
        <button
          type="button"
          className="button ghost small danger-text"
          onClick={() => onDelete(notebook)}
        >
          Supprimer
        </button>
      </div>
    </article>
  )
}
