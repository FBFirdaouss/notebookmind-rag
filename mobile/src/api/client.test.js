const { createClient, ApiError } = require('./client')
const { createTokenStore } = require('./tokenStore')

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

function makeClient(fetchImpl, tokenStore) {
  return createClient({ baseUrl: '', fetchFn: fetchImpl, tokenStore })
}

describe('client API mobile', () => {
  it('convertit un ProblemDetail en ApiError', async () => {
    const store = createTokenStore()
    const client = makeClient(
      async () =>
        jsonResponse(400, {
          title: 'Requete invalide',
          detail: 'Le titre est obligatoire.',
          code: 'VALIDATION_FAILED',
          traceId: 'trace-42',
          errors: [{ field: 'title', message: 'ne doit pas etre vide' }],
        }),
      store,
    )

    const failure = await client.request('/api/v1/notebooks', { auth: false }).catch((e) => e)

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
    const store = createTokenStore()
    const client = makeClient(async () => emptyResponse(), store)
    await expect(
      client.request('/api/v1/notebooks/1', { auth: false }),
    ).resolves.toBeNull()
  })

  it('signale une erreur reseau normalisee', async () => {
    const store = createTokenStore()
    const client = makeClient(async () => {
      throw new TypeError('offline')
    }, store)

    const failure = await client.request('/api/v1/notebooks', { auth: false }).catch((e) => e)

    expect(failure).toBeInstanceOf(ApiError)
    expect(failure).toMatchObject({ status: 0, code: 'NETWORK_ERROR' })
  })

  it('renouvelle le jeton une fois puis rejoue la requete', async () => {
    const store = createTokenStore()
    await store.setTokens({ accessToken: 'old-access', refreshToken: 'refresh-1' })
    let notebookCalls = 0
    const calls = []
    const client = makeClient(async (url, options) => {
      calls.push({ url, options })
      if (url === '/api/v1/notebooks') {
        notebookCalls += 1
        return notebookCalls === 1
          ? jsonResponse(401, { code: 'UNAUTHORIZED', title: 'Expire' })
          : jsonResponse(200, { content: [] })
      }
      if (url === '/api/v1/auth/refresh') {
        return jsonResponse(200, {
          accessToken: 'new-access',
          refreshToken: 'refresh-2',
          accessTokenExpiresAt: '2030-01-01T00:00:00Z',
          refreshTokenExpiresAt: '2030-01-08T00:00:00Z',
        })
      }
      throw new Error(`URL inattendue : ${url}`)
    }, store)

    await expect(client.request('/api/v1/notebooks')).resolves.toEqual({ content: [] })

    expect(calls).toHaveLength(3)
    expect(calls[0].options.headers.Authorization).toBe('Bearer old-access')
    expect(calls[1].url).toBe('/api/v1/auth/refresh')
    expect(JSON.parse(calls[1].options.body)).toEqual({ refreshToken: 'refresh-1' })
    expect(calls[2].options.headers.Authorization).toBe('Bearer new-access')
    expect(store.getTokens()).toMatchObject({
      accessToken: 'new-access',
      refreshToken: 'refresh-2',
    })
  })

  it('partage un seul refresh entre requetes concurrentes', async () => {
    const store = createTokenStore()
    await store.setTokens({ accessToken: 'old-access', refreshToken: 'refresh-1' })
    const counts = { a: 0, b: 0, refresh: 0 }
    const client = makeClient(async (url) => {
      if (url === '/api/v1/a') {
        counts.a += 1
        return counts.a === 1
          ? jsonResponse(401, { code: 'UNAUTHORIZED' })
          : jsonResponse(200, { value: 'a' })
      }
      if (url === '/api/v1/b') {
        counts.b += 1
        return counts.b === 1
          ? jsonResponse(401, { code: 'UNAUTHORIZED' })
          : jsonResponse(200, { value: 'b' })
      }
      if (url === '/api/v1/auth/refresh') {
        counts.refresh += 1
        return jsonResponse(200, { accessToken: 'new-access', refreshToken: 'refresh-2' })
      }
      throw new Error(`URL inattendue : ${url}`)
    }, store)

    const [a, b] = await Promise.all([
      client.request('/api/v1/a'),
      client.request('/api/v1/b'),
    ])

    expect(a).toEqual({ value: 'a' })
    expect(b).toEqual({ value: 'b' })
    expect(counts.refresh).toBe(1)
  })

  it('vide la session quand le refresh est refuse', async () => {
    const store = createTokenStore()
    await store.setTokens({ accessToken: 'old-access', refreshToken: 'refresh-1' })
    const client = makeClient(async (url) => {
      if (url === '/api/v1/notebooks') {
        return jsonResponse(401, { code: 'UNAUTHORIZED' })
      }
      return jsonResponse(401, {
        code: 'INVALID_REFRESH_TOKEN',
        detail: 'Jeton de renouvellement invalide.',
      })
    }, store)

    await expect(client.request('/api/v1/notebooks')).rejects.toMatchObject({
      code: 'INVALID_REFRESH_TOKEN',
    })
    expect(store.getTokens()).toBeNull()
  })

  it('ne tente pas de refresh sur une route publique', async () => {
    const store = createTokenStore()
    let calls = 0
    const client = makeClient(async () => {
      calls += 1
      return jsonResponse(401, { code: 'UNAUTHORIZED' })
    }, store)

    await expect(
      client.request('/api/v1/auth/login', { method: 'POST', auth: false, body: {} }),
    ).rejects.toMatchObject({ status: 401 })
    expect(calls).toBe(1)
  })

  it('persiste et restaure les jetons via le hook de stockage', async () => {
    let saved = null
    const persistence = {
      load: async () => saved,
      save: async (value) => {
        saved = value
      },
      clear: async () => {
        saved = null
      },
    }
    const first = createTokenStore()
    first.registerPersistence(persistence)
    await first.setTokens({ accessToken: 'a1', refreshToken: 'r1' })
    expect(JSON.parse(saved)).toMatchObject({ accessToken: 'a1', refreshToken: 'r1' })

    const second = createTokenStore()
    second.registerPersistence(persistence)
    await second.init()
    expect(second.getTokens()).toMatchObject({ accessToken: 'a1', refreshToken: 'r1' })

    await second.clearTokens()
    expect(saved).toBeNull()
  })
})
