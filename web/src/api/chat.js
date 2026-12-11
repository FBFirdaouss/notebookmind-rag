import { request } from './client.js'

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

export const chatApi = {
  listConversations: (notebookId, { page = 0, size = 30 } = {}) =>
    request(
      `/api/v1/notebooks/${notebookId}/conversations${query({
        page,
        size,
        sort: 'updatedAt,desc',
      })}`,
    ),

  createConversation: (notebookId, title) =>
    request(`/api/v1/notebooks/${notebookId}/conversations`, {
      method: 'POST',
      body: title ? { title } : {},
    }),

  getConversation: (notebookId, conversationId) =>
    request(`/api/v1/notebooks/${notebookId}/conversations/${conversationId}`),

  deleteConversation: (notebookId, conversationId) =>
    request(`/api/v1/notebooks/${notebookId}/conversations/${conversationId}`, {
      method: 'DELETE',
    }),

  listMessages: (conversationId, { page = 0, size = 50 } = {}) =>
    request(
      `/api/v1/conversations/${conversationId}/messages${query({
        page,
        size,
        sort: 'createdAt,asc',
      })}`,
    ),

  getMessage: (conversationId, messageId, { signal } = {}) =>
    request(`/api/v1/conversations/${conversationId}/messages/${messageId}`, {
      signal,
    }),

  ask: (conversationId, payload) =>
    request(`/api/v1/conversations/${conversationId}/messages`, {
      method: 'POST',
      body: payload,
    }),
}
