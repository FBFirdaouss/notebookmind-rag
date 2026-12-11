import { Link } from 'react-router-dom'
import { LogoMark } from '../../components/ui/LogoMark.jsx'

export default function AuthShell({ children }) {
  return (
    <div className="auth-shell">
      <aside className="auth-aside">
        <Link to="/" className="brand brand-light">
          <LogoMark />
          <span>NotebookMind</span>
        </Link>
        <div className="auth-pitch">
          <p className="eyebrow">Assistant pedagogique</p>
          <h1>Vos cours, interrogeables.</h1>
          <p className="auth-lead">
            Importez jusqu’a quatre documents, posez vos questions et obtenez des
            reponses sourcees. Explorez le graphe des concepts, puis comparez les
            modes RAG, GraphRAG et hybride.
          </p>
          <ul className="auth-features">
            <li>
              <span aria-hidden="true">◆</span> Citations avec document, page et extrait
            </li>
            <li>
              <span aria-hidden="true">◇</span> Refus explicite si l’information est absente
            </li>
            <li>
              <span aria-hidden="true">◈</span> Trois modes de recuperation comparables
            </li>
          </ul>
        </div>
        <p className="auth-footnote">
          Aucune reponse n’est inventee : chaque affirmation doit citer un passage
          reellement indexe.
        </p>
      </aside>
      <main className="auth-panel">
        <div className="auth-card">{children}</div>
      </main>
    </div>
  )
}
