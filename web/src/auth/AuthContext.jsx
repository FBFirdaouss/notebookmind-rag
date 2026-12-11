import {
  createContext,
  useCallback,
  useContext,
  useEffect,
  useMemo,
  useRef,
  useState,
} from 'react'
import { authApi } from '../api/auth.js'
import {
  clearTokens,
  getTokens,
  setTokens,
  subscribeToAuthChanges,
} from '../api/tokenStore.js'

const AuthContext = createContext(null)

export function AuthProvider({ children }) {
  const [status, setStatus] = useState(getTokens() ? 'loading' : 'anonymous')
  const [user, setUser] = useState(null)
  const mounted = useRef(true)

  const bootstrap = useCallback(async () => {
    if (!getTokens()) {
      setUser(null)
      setStatus('anonymous')
      return
    }
    setStatus('loading')
    try {
      const profile = await authApi.me()
      if (mounted.current) {
        setUser(profile)
        setStatus('authenticated')
      }
    } catch {
      clearTokens()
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
      subscribeToAuthChanges(() => {
        if (!getTokens()) {
          setUser(null)
          setStatus('anonymous')
        }
      }),
    [],
  )

  const applyAuth = useCallback((auth) => {
    setTokens({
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
      const auth = await authApi.login(credentials)
      applyAuth(auth)
      return auth.user
    },
    [applyAuth],
  )

  const register = useCallback(
    async (payload) => {
      const auth = await authApi.register(payload)
      applyAuth(auth)
      return auth.user
    },
    [applyAuth],
  )

  const logout = useCallback(async () => {
    const refreshToken = getTokens()?.refreshToken
    try {
      if (refreshToken) {
        await authApi.logout(refreshToken)
      }
    } catch {
      // La deconnexion locale reste prioritaire meme si le serveur est injoignable.
    }
    clearTokens()
    setUser(null)
    setStatus('anonymous')
  }, [])

  const value = useMemo(
    () => ({
      status,
      user,
      login,
      register,
      logout,
      refresh: bootstrap,
    }),
    [status, user, login, register, logout, bootstrap],
  )

  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>
}

export function useAuth() {
  const context = useContext(AuthContext)
  if (!context) {
    throw new Error('useAuth doit etre utilise dans AuthProvider.')
  }
  return context
}
