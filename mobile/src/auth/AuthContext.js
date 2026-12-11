const React = require('react')
const { createContext, useCallback, useContext, useEffect, useMemo, useRef, useState } = React
const services = require('../api/services')

const AuthContext = createContext(null)

function AuthProvider({ children }) {
  const [status, setStatus] = useState('loading')
  const [user, setUser] = useState(null)
  const mounted = useRef(true)

  const bootstrap = useCallback(async () => {
    await services.tokenStore.init()
    if (!services.tokenStore.getTokens()) {
      if (mounted.current) {
        setUser(null)
        setStatus('anonymous')
      }
      return
    }
    try {
      const profile = await services.authApi.me()
      if (mounted.current) {
        setUser(profile)
        setStatus('authenticated')
      }
    } catch {
      await services.tokenStore.clearTokens()
      if (mounted.current) {
        setUser(null)
        setStatus('anonymous')
      }
    }
  }, [])

  useEffect(() => {
    mounted.current = true
    bootstrap()
    return () => {
      mounted.current = false
    }
  }, [bootstrap])

  useEffect(
    () =>
      services.tokenStore.subscribe(() => {
        if (!services.tokenStore.getTokens()) {
          setUser(null)
          setStatus('anonymous')
        }
      }),
    [],
  )

  const applyAuth = useCallback(async (auth) => {
    await services.tokenStore.setTokens({
      accessToken: auth.accessToken,
      refreshToken: auth.refreshToken,
      accessTokenExpiresAt: auth.accessTokenExpiresAt,
      refreshTokenExpiresAt: auth.refreshTokenExpiresAt,
    })
    setUser(auth.user)
    setStatus('authenticated')
  }, [])

  const login = useCallback(
    async (credentials) => {
      const auth = await services.authApi.login(credentials)
      await applyAuth(auth)
      return auth.user
    },
    [applyAuth],
  )

  const register = useCallback(
    async (payload) => {
      const auth = await services.authApi.register(payload)
      await applyAuth(auth)
      return auth.user
    },
    [applyAuth],
  )

  const logout = useCallback(async () => {
    const refreshToken = services.tokenStore.getTokens()?.refreshToken
    try {
      if (refreshToken) {
        await services.authApi.logout(refreshToken)
      }
    } catch {
      // Deconnexion locale prioritaire.
    }
    await services.tokenStore.clearTokens()
    setUser(null)
    setStatus('anonymous')
  }, [])

  const value = useMemo(
    () => ({ status, user, login, register, logout }),
    [status, user, login, register, logout],
  )

  return React.createElement(AuthContext.Provider, { value }, children)
}

function useAuth() {
  const context = useContext(AuthContext)
  if (!context) {
    throw new Error('useAuth doit etre utilise dans AuthProvider.')
  }
  return context
}

module.exports = { AuthProvider, useAuth }
