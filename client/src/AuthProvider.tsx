import { useCallback, useEffect, useMemo, useState } from 'react'
import type { PropsWithChildren } from 'react'
import { api, setAuthExpiredHandler } from './api'
import { AuthContext } from './authContext'

export function AuthProvider({ children }: PropsWithChildren) {
  const [signedIn, setSignedIn] = useState(false)
  const [sessionChecking, setSessionChecking] = useState(true)
  const [sessionError, setSessionError] = useState<string | null>(null)

  const expireSession = useCallback(() => {
    setSignedIn(false)
  }, [])

  const signIn = useCallback(async (idToken: string) => {
    setSessionError(null)
    await api.createGoogleSession(idToken)
    setSignedIn(true)
  }, [])

  useEffect(() => {
    setAuthExpiredHandler(expireSession)
    return () => setAuthExpiredHandler(() => {})
  }, [expireSession])

  useEffect(() => {
    let cancelled = false
    void api
      .getCurrentAuthSession()
      .then((session) => {
        if (!cancelled) setSignedIn(Boolean(session?.authenticated))
      })
      .catch((err: unknown) => {
        if (!cancelled) {
          setSessionError(err instanceof Error ? err.message : 'Could not restore your session.')
        }
      })
      .finally(() => {
        if (!cancelled) setSessionChecking(false)
      })
    return () => {
      cancelled = true
    }
  }, [])

  const signOut = useCallback(async () => {
    try {
      await api.deleteGoogleSession()
      window.google?.accounts.id.disableAutoSelect()
      setSignedIn(false)
      setSessionError(null)
      return true
    } catch (err) {
      setSessionError(err instanceof Error ? err.message : 'Could not sign out.')
      return false
    }
  }, [])

  const value = useMemo(
    () => ({ signedIn, sessionChecking, sessionError, signIn, signOut }),
    [signedIn, sessionChecking, sessionError, signIn, signOut],
  )
  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>
}
