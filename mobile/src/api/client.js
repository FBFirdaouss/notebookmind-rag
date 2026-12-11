class ApiError extends Error {
  constructor(message, { status = 0, code = null, violations = [], traceId = null } = {}) {
    super(message)
    this.name = 'ApiError'
    this.status = status
    this.code = code
    this.violations = violations
    this.traceId = traceId
  }
}

function isApiError(error) {
  return error instanceof ApiError
}

function isFormData(body) {
  return Boolean(body) && typeof body === 'object' && typeof body.append === 'function'
}

/**
 * Client HTTP authentifie, portable Web/Mobile, injectable pour les tests.
 *
 * @param {object} options
 * @param {string} [options.baseUrl]
 * @param {Function} [options.fetchFn]
 * @param {object} options.tokenStore  magasin cree par tokenStore.js
 */
function createClient({ baseUrl = '', fetchFn, tokenStore } = {}) {
  const doFetch = fetchFn || ((...args) => fetch(...args))
  const base = (baseUrl || '').replace(/\/$/, '')
  let refreshPromise = null

  async function toApiError(response) {
    let problem = null
    try {
      problem = await response.json()
    } catch {
      problem = null
    }
    const message =
      (problem && (problem.detail || problem.title)) || `Erreur HTTP ${response.status}.`
    return new ApiError(message, {
      status: response.status,
      code: problem?.code ?? null,
      violations: Array.isArray(problem?.errors) ? problem.errors : [],
      traceId: problem?.traceId ?? null,
    })
  }

  async function refreshAccessToken() {
    const tokens = tokenStore.getTokens()
    if (!tokens?.refreshToken) {
      throw new ApiError('Votre session a expire. Reconnectez-vous.', {
        status: 401,
        code: 'UNAUTHORIZED',
      })
    }
    if (!refreshPromise) {
      refreshPromise = (async () => {
        let response
        try {
          response = await doFetch(`${base}/api/v1/auth/refresh`, {
            method: 'POST',
            headers: { 'Content-Type': 'application/json' },
            body: JSON.stringify({ refreshToken: tokens.refreshToken }),
          })
        } catch {
          throw new ApiError(
            'Impossible de joindre le serveur pour renouveler la session.',
            { status: 0, code: 'NETWORK_ERROR' },
          )
        }
        if (!response.ok) {
          const error = await toApiError(response)
          await tokenStore.clearTokens()
          throw error
        }
        const data = await response.json()
        await tokenStore.setTokens({
          accessToken: data.accessToken,
          refreshToken: data.refreshToken,
          accessTokenExpiresAt: data.accessTokenExpiresAt,
          refreshTokenExpiresAt: data.refreshTokenExpiresAt,
        })
        return data
      })().finally(() => {
        refreshPromise = null
      })
    }
    return refreshPromise
  }

  async function request(path, options = {}) {
    const {
      method = 'GET',
      body,
      headers = {},
      auth = true,
      signal,
      retryOnUnauthorized = true,
    } = options

    const tokens = tokenStore.getTokens()
    const requestHeaders = { ...headers }
    let payload
    if (body !== undefined) {
      if (isFormData(body)) {
        payload = body
      } else {
        requestHeaders['Content-Type'] =
          requestHeaders['Content-Type'] || 'application/json'
        payload = JSON.stringify(body)
      }
    }
    if (auth && tokens?.accessToken) {
      requestHeaders.Authorization = `Bearer ${tokens.accessToken}`
    }

    let response
    try {
      response = await doFetch(`${base}${path}`, {
        method,
        headers: requestHeaders,
        body: payload,
        signal,
      })
    } catch (error) {
      if (error?.name === 'AbortError') {
        throw error
      }
      throw new ApiError(
        'Impossible de joindre le serveur. Verifiez que le backend est demarre.',
        { status: 0, code: 'NETWORK_ERROR' },
      )
    }

    if (response.status === 401 && auth && retryOnUnauthorized) {
      await refreshAccessToken()
      return request(path, { ...options, retryOnUnauthorized: false })
    }

    if (!response.ok) {
      throw await toApiError(response)
    }
    if (response.status === 204) {
      return null
    }

    const text = await response.text()
    if (!text) {
      return null
    }
    try {
      return JSON.parse(text)
    } catch {
      throw new ApiError('La reponse du serveur est illisible.', {
        status: response.status,
        code: 'INVALID_RESPONSE',
      })
    }
  }

  return { request }
}

module.exports = { createClient, ApiError, isApiError }
