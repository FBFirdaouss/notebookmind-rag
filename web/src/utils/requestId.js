/**
 * Identifiant idempotent pour une question de chat.
 *
 * crypto.randomUUID est disponible dans les navigateurs modernes et dans Node 19+.
 * Le repli garde l'application utilisable dans un contexte non securise.
 */
export function newClientRequestId() {
  if (typeof globalThis.crypto?.randomUUID === 'function') {
    return globalThis.crypto.randomUUID()
  }
  return `req-${Date.now().toString(36)}-${Math.random().toString(36).slice(2, 10)}`
}
