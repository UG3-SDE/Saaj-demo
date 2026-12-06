import { useCallback, useEffect, useState, type ReactNode } from 'react'
import { ApiError, apiRequest, invalidateCsrfToken, setUnauthorizedListener } from './api'
import { AuthContext, type SessionUser } from './authContext'

export { useAuth, type SessionUser } from './authContext'

interface SessionPayload {
  id: string
  displayName: string
  admin: boolean
  leader: boolean
}

export function AuthProvider({ children }: { children: ReactNode }) {
  const [user, setUser] = useState<SessionUser | null>(null)
  const [loading, setLoading] = useState(true)
  const [isLeader, setIsLeader] = useState(false)
  const [isAdmin, setIsAdmin] = useState(false)

  const applySession = useCallback((payload: SessionPayload | null) => {
    if (!payload) {
      setUser(null)
      setIsLeader(false)
      setIsAdmin(false)
      return
    }
    setUser({ id: payload.id, displayName: payload.displayName })
    setIsLeader(Boolean(payload.leader))
    setIsAdmin(Boolean(payload.admin))
  }, [])

  const refreshSession = useCallback(async (signal?: AbortSignal) => {
    try {
      const payload = await apiRequest<SessionPayload>('/api/auth/session', {
        method: 'GET',
        signal,
        suppressUnauthorizedEvent: true,
      })
      applySession(payload)
    } catch (err) {
      if (err instanceof DOMException && err.name === 'AbortError') {
        return
      }
      if (err instanceof ApiError && err.status === 401) {
        applySession(null)
        return
      }
      applySession(null)
    }
  }, [applySession])

  useEffect(() => {
    const controller = new AbortController()
    refreshSession(controller.signal).finally(() => {
      if (!controller.signal.aborted) {
        setLoading(false)
      }
    })
    return () => controller.abort()
  }, [refreshSession])

  useEffect(() => {
    setUnauthorizedListener(() => {
      applySession(null)
    })
    return () => setUnauthorizedListener(null)
  }, [applySession])

  const login = useCallback(async (email: string, password: string): Promise<SessionUser> => {
    const payload = await apiRequest<SessionPayload>('/api/auth/login', {
      method: 'POST',
      body: { email, password },
      suppressUnauthorizedEvent: true,
    })
    // Login rotates the HTTP session ID and clears the old CSRF token on the server.
    invalidateCsrfToken()
    applySession(payload)
    return { id: payload.id, displayName: payload.displayName }
  }, [applySession])

  const register = useCallback(
    async (displayName: string, email: string, password: string): Promise<SessionUser> => {
      await apiRequest('/api/auth/register', {
        method: 'POST',
        body: { displayName, email, password },
        suppressUnauthorizedEvent: true,
      })
      return login(email, password)
    },
    [login],
  )

  const logout = useCallback(async (): Promise<void> => {
    try {
      await apiRequest('/api/auth/logout', {
        method: 'POST',
        suppressUnauthorizedEvent: true,
      })
    } catch (err) {
      if (!(err instanceof ApiError && err.status === 401)) {
        throw err
      }
    } finally {
      invalidateCsrfToken()
      applySession(null)
    }
  }, [applySession])

  const requestPasswordRecovery = useCallback(async (email: string): Promise<void> => {
    await apiRequest('/api/auth/recovery', {
      method: 'POST',
      body: { email },
      suppressUnauthorizedEvent: true,
    })
  }, [])

  const resetPassword = useCallback(async (token: string, password: string): Promise<void> => {
    await apiRequest('/api/auth/reset', {
      method: 'POST',
      body: { token, password },
      suppressUnauthorizedEvent: true,
    })
    invalidateCsrfToken()
    applySession(null)
  }, [applySession])

  return (
    <AuthContext.Provider
      value={{
        user,
        loading,
        isLeader,
        isAdmin,
        refreshSession: () => refreshSession(),
        login,
        register,
        logout,
        requestPasswordRecovery,
        resetPassword,
      }}
    >
      {children}
    </AuthContext.Provider>
  )
}
