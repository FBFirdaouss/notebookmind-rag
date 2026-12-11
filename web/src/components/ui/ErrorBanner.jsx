export default function ErrorBanner({
  title = 'Une erreur est survenue',
  message,
  violations = [],
  traceId,
  children,
}) {
  return (
    <div className="error-banner" role="alert">
      <div className="error-banner-icon" aria-hidden="true">
        !
      </div>
      <div className="error-banner-body">
        <strong>{title}</strong>
        {message ? <p>{message}</p> : null}
        {violations.length > 0 ? (
          <ul className="error-banner-list">
            {violations.map((violation, index) => (
              <li key={`${violation.field || 'champ'}-${index}`}>
                {violation.field ? <code>{violation.field}</code> : null}{' '}
                {violation.message}
              </li>
            ))}
          </ul>
        ) : null}
        {traceId && traceId !== '-' ? (
          <p className="error-banner-trace">Trace : {traceId}</p>
        ) : null}
        {children}
      </div>
    </div>
  )
}
