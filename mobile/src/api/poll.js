function abortError() {
  const error = new Error('Requete annulee.')
  error.name = 'AbortError'
  return error
}

function delay(milliseconds, signal) {
  return new Promise((resolve, reject) => {
    if (signal?.aborted) {
      reject(abortError())
      return
    }
    const timer = setTimeout(resolve, milliseconds)
    const onAbort = () => {
      clearTimeout(timer)
      reject(abortError())
    }
    signal?.addEventListener('abort', onAbort, { once: true })
  })
}

async function pollMessage({
  conversationId,
  messageId,
  fetchMessage,
  onUpdate,
  intervalMs = 1000,
  timeoutMs = 120000,
  signal,
}) {
  const startedAt = Date.now()
  for (;;) {
    const message = await fetchMessage(conversationId, messageId, signal)
    if (onUpdate) onUpdate(message)
    if (!message.processing) {
      return message
    }
    if (Date.now() - startedAt > timeoutMs) {
      throw new Error(
        'Le traitement prend trop de temps. Reessayez dans quelques instants.',
      )
    }
    await delay(intervalMs, signal)
  }
}

module.exports = { pollMessage, delay, abortError }
