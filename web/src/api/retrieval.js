import { request } from './client.js'

export const retrievalApi = {
  compare: (notebookId, question) =>
    request(`/api/v1/notebooks/${notebookId}/retrieval/compare`, {
      method: 'POST',
      body: { question },
    }),
}
