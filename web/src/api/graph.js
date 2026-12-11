import { request } from './client.js'

export const graphApi = {
  overview: (notebookId) =>
    request(`/api/v1/notebooks/${notebookId}/graph`),

  search: (notebookId, text) =>
    request(
      `/api/v1/notebooks/${notebookId}/graph/search?q=${encodeURIComponent(text)}`,
    ),

  neighborhood: (notebookId, entityId, depth = 2) =>
    request(
      `/api/v1/notebooks/${notebookId}/graph/entities/${entityId}?depth=${depth}`,
    ),

  reindex: (notebookId) =>
    request(`/api/v1/notebooks/${notebookId}/graph/reindex`, { method: 'POST' }),
}
