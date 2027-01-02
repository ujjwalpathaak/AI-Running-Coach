import { createContext, useContext } from 'react'

export interface AuthContextValue {
  signedIn: boolean
  sessionChecking: boolean
  sessionError: string | null
  signIn: (idToken: string) => Promise<void>
  signOut: () => Promise<boolean>
}

export const AuthContext = createContext<AuthContextValue | null>(null)

export function useAuth(): AuthContextValue {
  const context = useContext(AuthContext)
  if (!context) throw new Error('useAuth must be used within AuthProvider')
  return context
}
