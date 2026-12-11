export default function Spinner({ label = 'Chargement…', size = 'md' }) {
  return (
    <span className={`spinner spinner-${size}`} role="status" aria-label={label}>
      <span className="sr-only">{label}</span>
    </span>
  )
}

export function PageLoader({ label = 'Chargement…' }) {
  return (
    <div className="page-loader">
      <Spinner size="lg" label={label} />
      <p>{label}</p>
    </div>
  )
}
