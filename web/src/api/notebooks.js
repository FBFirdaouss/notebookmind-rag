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

export const notebooksApi = {
  list: ({ page = 0, size = 50 } = {}) =>
    request(`/api/v1/notebooks${query({ page, size, sort: 'updatedAt,desc' })}`),

  get: (notebookId) => request(`/api/v1/notebooks/${notebookId}`),

  stats: (notebookId) => request(`/api/v1/notebooks/${notebookId}/stats`),

  create: (payload) =>
    request('/api/v1/notebooks', { method: 'POST', body: payload }),

  update: (notebookId, payload) =>
    request(`/api/v1/notebooks/${notebookId}`, {
      method: 'PATCH',
      body: payload,
    }),

  remove: (notebookId) =>
    request(`/api/v1/notebooks/${notebookId}`, { method: 'DELETE' }),
}
