/**
 * Magasin de jetons en memoire, avec persistance optionnelle branchee par l'app.
 *
 * Sur mobile, la persistance est fournie par expo-secure-store (voir
 * securePersistence.js) et enregistree avant le premier bootstrap. Les tests
 * utilisent des instances fraiches sans aucune dependance native.
 */
function createTokenStore() {
  let current = null
  let persistence = null
  const listeners = new Set()

  function notify() {
    listeners.forEach((listener) => listener())
  }

  async function persist() {
    if (!persistence) {
      return
    }
    try {
      if (current) {
        await persistence.save(JSON.stringify(current))
      } else {
        await persistence.clear()
      }
    } catch {
      // La session reste utilisable en memoire si le stockage securise echoue.
    }
  }

  return {
    registerPersistence(next) {
      persistence = next
    },

    async init() {
      if (!persistence || current) {
        return current
      }
      try {
        const raw = await persistence.load()
        if (raw) {
          const parsed = JSON.parse(raw)
          if (parsed && typeof parsed.accessToken === 'string') {
            current = parsed
          }
        }
      } catch {
        current = null
      }
      return current
    },

    getTokens() {
      return current
    },

    async setTokens(tokens) {
      current = tokens
        ? {
            accessToken: tokens.accessToken,
            refreshToken: tokens.refreshToken,
            accessTokenExpiresAt: tokens.accessTokenExpiresAt ?? null,
            refreshTokenExpiresAt: tokens.refreshTokenExpiresAt ?? null,
          }
        : null
      notify()
      await persist()
    },

    async clearTokens() {
      if (!current) {
        return
      }
      current = null
      notify()
      await persist()
    },

    subscribe(listener) {
      listeners.add(listener)
      return () => listeners.delete(listener)
    },
  }
}

const store = createTokenStore()

module.exports = { createTokenStore, store }
