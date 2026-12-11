import { afterEach, describe, expect, it, vi } from 'vitest'
import { ApiError, request } from './client.js'
import { clearTokens, getTokens, setTokens } from './tokenStore.js'

function jsonResponse(status, body) {
  return {
    ok: status >= 200 && status < 300,
    status,
    json: async () => body,
    text: async () => JSON.stringify(body),
  }
}

function emptyResponse(status = 204) {
  return {
    ok: status >= 200 && status < 300,
    status,
    json: async () => null,
    text: async () => '',
  }
}

describe('client API', () => {
  afterEach(() => {
    clearTokens()
    vi.unstubAllGlobals()
    vi.restoreAllMocks()
  })

  it('convertit un ProblemDetail en ApiError', async () => {
    const fetchMock = vi.fn().mockResolvedValue(
      jsonResponse(400, {
        title: 'Requete invalide',
        detail: 'Le titre est obligatoire.',
        code: 'VALIDATION_FAILED',
        traceId: 'trace-42',
        errors: [{ field: 'title', message: 'ne doit pas etre vide' }],
      }),
    )
    vi.stubGlobal('fetch', fetchMock)

    const failure = await request('/api/v1/notebooks', { auth: false }).catch(
      (error) => error,
    )

    expect(failure).toBeInstanceOf(ApiError)
    expect(failure).toMatchObject({
      status: 400,
      code: 'VALIDATION_FAILED',
      traceId: 'trace-42',
      message: 'Le titre est obligatoire.',
    })
    expect(failure.violations).toEqual([
      { field: 'title', message: 'ne doit pas etre vide' },
    ])
  })

  it('retourne null pour un 204 sans corps', async () => {
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue(emptyResponse()))
    await expect(request('/api/v1/notebooks/1', { auth: false })).resolves.toBeNull()
  })

  it('signale une erreur reseau normalisee', async () => {
    vi.stubGlobal('fetch', vi.fn().mockRejectedValue(new TypeError('offline')))

    const failure = await request('/api/v1/notebooks', { auth: false }).catch(
      (error) => error,
    )

    expect(failure).toBeInstanceOf(ApiError)
    expect(failure).toMatchObject({ status: 0, code: 'NETWORK_ERROR' })
  })

  it('renouvelle le jeton une fois puis rejoue la requete', async () => {
    setTokens({ accessToken: 'old-access', refreshToken: 'refresh-1' })
    let notebookCalls = 0
    const fetchMock = vi.fn().mockImplementation((url) => {
      if (url === '/api/v1/notebooks') {
        notebookCalls += 1
        return Promise.resolve(
          notebookCalls === 1
            ? jsonResponse(401, { code: 'UNAUTHORIZED', title: 'Expire' })
            : jsonResponse(200, { content: [] }),
        )
      }
      if (url === '/api/v1/auth/refresh') {
        return Promise.resolve(
          jsonResponse(200, {
            accessToken: 'new-access',
            refreshToken: 'refresh-2',
            accessTokenExpiresAt: '2030-01-01T00:00:00Z',
            refreshTokenExpiresAt: '2030-01-08T00:00:00Z',
          }),
        )
      }
      return Promise.reject(new Error(`URL inattendue : ${url}`))
    })
    vi.stubGlobal('fetch', fetchMock)

    await expect(request('/api/v1/notebooks')).resolves.toEqual({ content: [] })

    expect(fetchMock).toHaveBeenCalledTimes(3)
    const firstHeaders = fetchMock.mock.calls[0][1].headers
    const refreshCall = fetchMock.mock.calls[1]
    const retryHeaders = fetchMock.mock.calls[2][1].headers
    expect(firstHeaders.Authorization).toBe('Bearer old-access')
    expect(refreshCall[0]).toBe('/api/v1/auth/refresh')
    expect(JSON.parse(refreshCall[1].body)).toEqual({ refreshToken: 'refresh-1' })
    expect(retryHeaders.Authorization).toBe('Bearer new-access')
    expect(getTokens()).toMatchObject({
      accessToken: 'new-access',
      refreshToken: 'refresh-2',
    })
  })

  it('partage un seul refresh entre requetes concurrentes', async () => {
    setTokens({ accessToken: 'old-access', refreshToken: 'refresh-1' })
    const calls = { a: 0, b: 0, refresh: 0 }
    const fetchMock = vi.fn().mockImplementation((url) => {
      if (url === '/api/v1/a') {
        calls.a += 1
        return Promise.resolve(
          calls.a === 1
            ? jsonResponse(401, { code: 'UNAUTHORIZED' })
            : jsonResponse(200, { value: 'a' }),
        )
      }
      if (url === '/api/v1/b') {
        calls.b += 1
        return Promise.resolve(
          calls.b === 1
            ? jsonResponse(401, { code: 'UNAUTHORIZED' })
            : jsonResponse(200, { value: 'b' }),
        )
      }
      if (url === '/api/v1/auth/refresh') {
        calls.refresh += 1
        return Promise.resolve(
          jsonResponse(200, {
            accessToken: 'new-access',
            refreshToken: 'refresh-2',
          }),
        )
      }
      return Promise.reject(new Error(`URL inattendue : ${url}`))
    })
    vi.stubGlobal('fetch', fetchMock)

    const [a, b] = await Promise.all([
      request('/api/v1/a'),
      request('/api/v1/b'),
    ])

    expect(a).toEqual({ value: 'a' })
    expect(b).toEqual({ value: 'b' })
    expect(calls.refresh).toBe(1)
  })

  it('vide la session quand le refresh est refuse', async () => {
    setTokens({ accessToken: 'old-access', refreshToken: 'refresh-1' })
    const fetchMock = vi.fn().mockImplementation((url) => {
      if (url === '/api/v1/notebooks') {
        return Promise.resolve(jsonResponse(401, { code: 'UNAUTHORIZED' }))
      }
      return Promise.resolve(
        jsonResponse(401, {
          code: 'INVALID_REFRESH_TOKEN',
          detail: 'Jeton de renouvellement invalide.',
        }),
      )
    })
    vi.stubGlobal('fetch', fetchMock)

    await expect(request('/api/v1/notebooks')).rejects.toMatchObject({
      code: 'INVALID_REFRESH_TOKEN',
    })
    expect(getTokens()).toBeNull()
  })

  it('ne tente pas de refresh sur une route publique', async () => {
    const fetchMock = vi
      .fn()
      .mockResolvedValue(jsonResponse(401, { code: 'UNAUTHORIZED' }))
    vi.stubGlobal('fetch', fetchMock)

    await expect(
      request('/api/v1/auth/login', { method: 'POST', auth: false, body: {} }),
    ).rejects.toMatchObject({ status: 401 })
    expect(fetchMock).toHaveBeenCalledTimes(1)
  })
})
