import { request } from './client.js'

export const documentsApi = {
  list: (notebookId) =>
    request(`/api/v1/notebooks/${notebookId}/documents`),

  get: (notebookId, documentId) =>
    request(`/api/v1/notebooks/${notebookId}/documents/${documentId}`),

  status: (notebookId, documentId) =>
    request(`/api/v1/notebooks/${notebookId}/documents/${documentId}/status`),

  upload: (notebookId, file) => {
    const body = new FormData()
    body.append('file', file)
    return request(`/api/v1/notebooks/${notebookId}/documents`, {
      method: 'POST',
      body,
    })
  },

  reindex: (notebookId, documentId) =>
    request(`/api/v1/notebooks/${notebookId}/documents/${documentId}/reindex`, {
      method: 'POST',
    }),

  remove: (notebookId, documentId) =>
    request(`/api/v1/notebooks/${notebookId}/documents/${documentId}`, {
      method: 'DELETE',
    }),
}
