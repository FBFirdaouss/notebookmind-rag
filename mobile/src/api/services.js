const { API_BASE_URL } = require('../config')
const { createClient } = require('./client')
const { store: tokenStore } = require('./tokenStore')
const securePersistence = require('./securePersistence')

tokenStore.registerPersistence(securePersistence)

const client = createClient({ baseUrl: API_BASE_URL, tokenStore })

function query(params) {
  const search = new URLSearchParams()
  Object.entries(params).forEach(([key, value]) => {
    if (value !== undefined && value !== null && value !== '') {
      search.set(key, String(value))
    }
  })
  const suffix = search.toString()
  return suffix ? `?${suffix}` : ''
}

const authApi = {
  login: (credentials) =>
    client.request('/api/v1/auth/login', {
      method: 'POST',
      body: credentials,
      auth: false,
    }),
  register: (payload) =>
    client.request('/api/v1/auth/register', {
      method: 'POST',
      body: payload,
      auth: false,
    }),
  logout: (refreshToken) =>
    client.request('/api/v1/auth/logout', {
      method: 'POST',
      body: { refreshToken },
      auth: false,
    }),
  me: () => client.request('/api/v1/users/me'),
}

const notebooksApi = {
  list: ({ page = 0, size = 50 } = {}) =>
    client.request(`/api/v1/notebooks${query({ page, size, sort: 'updatedAt,desc' })}`),
  get: (notebookId) => client.request(`/api/v1/notebooks/${notebookId}`),
  stats: (notebookId) => client.request(`/api/v1/notebooks/${notebookId}/stats`),
  create: (payload) => client.request('/api/v1/notebooks', { method: 'POST', body: payload }),
  update: (notebookId, payload) =>
    client.request(`/api/v1/notebooks/${notebookId}`, { method: 'PATCH', body: payload }),
  remove: (notebookId) =>
    client.request(`/api/v1/notebooks/${notebookId}`, { method: 'DELETE' }),
}

const documentsApi = {
  list: (notebookId) => client.request(`/api/v1/notebooks/${notebookId}/documents`),
  upload: (notebookId, file) => {
    const body = new FormData()
    body.append('file', file)
    return client.request(`/api/v1/notebooks/${notebookId}/documents`, {
      method: 'POST',
      body,
    })
  },
  reindex: (notebookId, documentId) =>
    client.request(`/api/v1/notebooks/${notebookId}/documents/${documentId}/reindex`, {
      method: 'POST',
    }),
  remove: (notebookId, documentId) =>
    client.request(`/api/v1/notebooks/${notebookId}/documents/${documentId}`, {
      method: 'DELETE',
    }),
}

const chatApi = {
  listConversations: (notebookId, { page = 0, size = 30 } = {}) =>
    client.request(
      `/api/v1/notebooks/${notebookId}/conversations${query({
        page,
        size,
        sort: 'updatedAt,desc',
      })}`,
    ),
  createConversation: (notebookId, title) =>
    client.request(`/api/v1/notebooks/${notebookId}/conversations`, {
      method: 'POST',
      body: title ? { title } : {},
    }),
  deleteConversation: (notebookId, conversationId) =>
    client.request(`/api/v1/notebooks/${notebookId}/conversations/${conversationId}`, {
      method: 'DELETE',
    }),
  listMessages: (conversationId, { page = 0, size = 50 } = {}) =>
    client.request(
      `/api/v1/conversations/${conversationId}/messages${query({
        page,
        size,
        sort: 'createdAt,asc',
      })}`,
    ),
  getMessage: (conversationId, messageId, { signal } = {}) =>
    client.request(`/api/v1/conversations/${conversationId}/messages/${messageId}`, {
      signal,
    }),
  ask: (conversationId, payload) =>
    client.request(`/api/v1/conversations/${conversationId}/messages`, {
      method: 'POST',
      body: payload,
    }),
}

const graphApi = {
  overview: (notebookId) => client.request(`/api/v1/notebooks/${notebookId}/graph`),
  search: (notebookId, text) =>
    client.request(
      `/api/v1/notebooks/${notebookId}/graph/search?q=${encodeURIComponent(text)}`,
    ),
  neighborhood: (notebookId, entityId, depth = 2) =>
    client.request(
      `/api/v1/notebooks/${notebookId}/graph/entities/${entityId}?depth=${depth}`,
    ),
  reindex: (notebookId) =>
    client.request(`/api/v1/notebooks/${notebookId}/graph/reindex`, { method: 'POST' }),
}

const retrievalApi = {
  compare: (notebookId, question) =>
    client.request(`/api/v1/notebooks/${notebookId}/retrieval/compare`, {
      method: 'POST',
      body: { question },
    }),
}

module.exports = {
  client,
  tokenStore,
  authApi,
  notebooksApi,
  documentsApi,
  chatApi,
  graphApi,
  retrievalApi,
}
