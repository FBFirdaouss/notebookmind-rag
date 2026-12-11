const STORAGE_KEY = 'notebookmind.auth'

const listeners = new Set()

function readStorage() {
  try {
    const raw = window.localStorage.getItem(STORAGE_KEY)
    if (!raw) {
      return null
    }
    const parsed = JSON.parse(raw)
    if (!parsed || typeof parsed.accessToken !== 'string') {
      return null
    }
    return parsed
  } catch {
    return null
  }
}

let current = readStorage()

function persist(tokens) {
  try {
    if (tokens) {
      window.localStorage.setItem(STORAGE_KEY, JSON.stringify(tokens))
    } else {
      window.localStorage.removeItem(STORAGE_KEY)
    }
  } catch {
    // Le stockage peut etre indisponible (navigation privee stricte) : la session
    // reste utilisable en memoire jusqu'au rechargement.
  }
}

function notify() {
  listeners.forEach((listener) => listener())
}

export function getTokens() {
  return current
}

export function setTokens(tokens) {
  current = tokens
    ? {
        accessToken: tokens.accessToken,
        refreshToken: tokens.refreshToken,
        accessTokenExpiresAt: tokens.accessTokenExpiresAt ?? null,
        refreshTokenExpiresAt: tokens.refreshTokenExpiresAt ?? null,
      }
    : null
  persist(current)
  notify()
}

export function clearTokens() {
  if (!current) {
    return
  }
  current = null
  persist(null)
  notify()
}

export function subscribeToAuthChanges(listener) {
  listeners.add(listener)
  return () => listeners.delete(listener)
}
