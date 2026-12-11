import { request } from './client.js'

export const authApi = {
  login: (credentials) =>
    request('/api/v1/auth/login', {
      method: 'POST',
      body: credentials,
      auth: false,
    }),

  register: (payload) =>
    request('/api/v1/auth/register', {
      method: 'POST',
      body: payload,
      auth: false,
    }),

  logout: (refreshToken) =>
    request('/api/v1/auth/logout', {
      method: 'POST',
      body: { refreshToken },
      auth: false,
    }),

  me: () => request('/api/v1/users/me'),
}
