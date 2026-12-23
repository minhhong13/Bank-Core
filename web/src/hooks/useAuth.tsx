import { createContext, useContext, useEffect, useMemo, useRef, useState } from 'react'
import type { PropsWithChildren } from 'react'
import { bankService, dataSource } from '../services/serviceFactory'
import { API_SESSION_EXPIRED_EVENT } from '../services/errorHandling'
import { readOnlyReportsEnabled } from '../services/readOnly/config'
import type { UserSession } from '../types/bank'

const SESSION_KEY = 'bankcore-web-demo-session'
const SUPPRESS_RESTORE_KEY = 'bankcore-web-session-signed-out'
interface AuthValue {
  authenticated: boolean
  initializing: boolean
  session: UserSession | null
  displayName: string
  signIn: (username: string, password: string, remember?: boolean) => Promise<UserSession>
  replaceSession: (session: UserSession) => void
  signOut: () => void
}
const AuthContext = createContext<AuthValue | null>(null)

function readSession(): UserSession | null {
  if (readOnlyReportsEnabled || window.location.pathname.startsWith('/read-only')) return null
  try {
    if (window.sessionStorage.getItem(SUPPRESS_RESTORE_KEY)) return null
    const stored = dataSource === 'api'
      ? window.sessionStorage.getItem(SESSION_KEY)
      : window.sessionStorage.getItem(SESSION_KEY) ?? window.localStorage.getItem(SESSION_KEY)
    if (!stored) return null
    const session = JSON.parse(stored) as UserSession
    if (!session.userId || !session.role || !session.sessionVersion) return null
    return session
  } catch { return null }
}

function containsSession(storage: Storage, session: UserSession) {
  try {
    const raw = storage.getItem(SESSION_KEY)
    if (!raw) return false
    const stored = JSON.parse(raw) as UserSession
    if (session.accessToken) return stored.accessToken === session.accessToken
    if (session.mockSessionId) return stored.mockSessionId === session.mockSessionId
    return !stored.mockSessionId && stored.userId === session.userId && stored.sessionVersion === session.sessionVersion
  } catch { return false }
}

function clearStoredSession(session: UserSession) {
  try {
    for (const storage of [window.sessionStorage, window.localStorage]) {
      if (containsSession(storage, session)) storage.removeItem(SESSION_KEY)
    }
    window.sessionStorage.setItem(SUPPRESS_RESTORE_KEY, '1')
  } catch { /* no-op */ }
}

export function AuthProvider({ children }: PropsWithChildren) {
  const [restoredSession] = useState<UserSession | null>(readSession)
  const [session, setSession] = useState<UserSession | null>(null)
  const [initializing, setInitializing] = useState(Boolean(restoredSession))
  const currentSession = useRef(session)
  currentSession.current = session
  const persistSession = (value: UserSession, remember = true) => {
    currentSession.current = value
    setSession(value)
    try {
      window.sessionStorage.removeItem(SUPPRESS_RESTORE_KEY)
      window.sessionStorage.removeItem(SESSION_KEY)
      const storage = dataSource === 'api' ? window.sessionStorage : remember ? window.localStorage : window.sessionStorage
      storage.setItem(SESSION_KEY, JSON.stringify(value))
    } catch { /* session still works in memory in this browser tab */ }
  }
  useEffect(() => {
    if (!restoredSession) return
    let active = true
    void bankService.auth.validateSession(restoredSession).then((verified) => {
      if (active && !currentSession.current) {
        const remember = dataSource === 'mock' && containsSession(window.localStorage, restoredSession)
        persistSession({ ...verified, accessToken: restoredSession.accessToken }, remember)
      }
    }).catch(() => {
      if (active && !currentSession.current) {
        clearStoredSession(restoredSession)
      }
    }).finally(() => {
      if (active) setInitializing(false)
    })
    return () => { active = false }
    // Validate restored sessions before exposing them to protected screens.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [])
  useEffect(() => {
    if (dataSource !== 'api') return
    const expireSession = (event: Event) => {
      const expired = (event as Event & { session?: UserSession }).session
      if (!expired?.accessToken || !currentSession.current || expired.accessToken !== currentSession.current.accessToken) return
      currentSession.current = null
      setSession(null)
      clearStoredSession(expired)
    }
    window.addEventListener(API_SESSION_EXPIRED_EVENT, expireSession)
    return () => window.removeEventListener(API_SESSION_EXPIRED_EVENT, expireSession)
  }, [])
  useEffect(() => {
    if (dataSource !== 'mock' || !session) return
    const check = () => {
      void bankService.auth.validateSession(session).catch(() => {
        if (currentSession.current !== session) return
        currentSession.current = null
        setSession(null)
        clearStoredSession(session)
      })
    }
    window.addEventListener('storage', check)
    window.addEventListener('focus', check)
    const timer = window.setInterval(check, 60_000)
    return () => {
      window.removeEventListener('storage', check)
      window.removeEventListener('focus', check)
      window.clearInterval(timer)
    }
  }, [session])
  const signIn = async (username: string, password: string, remember = true) => {
    const next = await bankService.auth.signIn(username, password)
    persistSession(next, remember)
    return next
  }
  const replaceSession = (next: UserSession) => persistSession(next, dataSource !== 'api' && Boolean(currentSession.current && containsSession(window.localStorage, currentSession.current)))
  const signOut = () => {
    const active = session
    currentSession.current = null
    setSession(null)
    if (active) clearStoredSession(active)
    if (active) {
      void bankService.auth.signOut?.(active).catch(() => undefined)
    }
  }
  const value = useMemo(() => ({ authenticated: Boolean(session), initializing, session, displayName: session?.displayName ?? '', signIn, replaceSession, signOut }), [session, initializing])
  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>
}

export function useAuth() {
  const value = useContext(AuthContext)
  if (!value) throw new Error('useAuth must be used inside AuthProvider')
  return value
}
