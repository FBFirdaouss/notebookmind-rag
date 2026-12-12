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
          <p className="eyebrow">Teaching assistant</p>
          <h1>Your courses, queryable.</h1>
          <p className="auth-lead">
            Import up to four documents, ask your questions and get sourced
            answers. Explore the graph of concepts, then compare the RAG,
            GraphRAG and Hybrid modes.
          </p>
          <ul className="auth-features">
            <li>
              <span aria-hidden="true">◆</span> Citations with document, page and excerpt
            </li>
            <li>
              <span aria-hidden="true">◇</span> Explicit refusal when information is missing
            </li>
            <li>
              <span aria-hidden="true">◈</span> Three comparable retrieval modes
            </li>
          </ul>
        </div>
        <p className="auth-footnote">
          No answer is ever invented: every claim must cite a really indexed
          passage.
        </p>
      </aside>
      <main className="auth-panel">
        <div className="auth-card">{children}</div>
      </main>
    </div>
  )
}
