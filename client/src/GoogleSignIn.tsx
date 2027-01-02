import { useEffect, useRef, useState } from 'react'
import { useAuth } from './authContext'
import './GoogleSignIn.css'

function loadGoogleIdentity(): Promise<void> {
  if (window.google?.accounts.id) return Promise.resolve()

  return new Promise((resolve, reject) => {
    const existing = document.querySelector<HTMLScriptElement>(
      'script[src="https://accounts.google.com/gsi/client"]',
    )
    const script = existing ?? document.createElement('script')
    script.src = 'https://accounts.google.com/gsi/client'
    script.async = true
    script.defer = true
    script.addEventListener('load', () => resolve(), { once: true })
    script.addEventListener('error', () => reject(new Error('Google Sign-In could not be loaded.')), {
      once: true,
    })
    if (!existing) document.head.append(script)
  })
}

export function GoogleSignIn({ initialError }: { initialError?: string | null }) {
  const buttonRef = useRef<HTMLDivElement>(null)
  const { signIn } = useAuth()
  const [error, setError] = useState<string | null>(initialError ?? null)
  const clientId = import.meta.env.VITE_GOOGLE_CLIENT_ID?.trim()

  useEffect(() => {
    if (!clientId) return
    let cancelled = false
    const button = buttonRef.current

    void loadGoogleIdentity()
      .then(() => {
        if (cancelled || !button) return
        const googleIdentity = window.google?.accounts.id
        if (!googleIdentity) {
          setError('Google Sign-In could not be initialized. Please reload and try again.')
          return
        }
        googleIdentity.initialize({
          client_id: clientId,
          callback: ({ credential }) => {
            if (credential) {
              void signIn(credential).catch((cause: unknown) => {
                setError(cause instanceof Error ? cause.message : 'Google sign-in failed.')
              })
            } else {
              setError('Google did not return an ID token. Please try again.')
            }
          },
        })
        googleIdentity.renderButton(button, {
          theme: 'filled_black',
          size: 'large',
          text: 'continue_with',
          shape: 'rectangular',
        })
      })
      .catch((cause: unknown) => {
        if (!cancelled) {
          setError(cause instanceof Error ? cause.message : 'Google Sign-In could not be loaded.')
        }
      })

    return () => {
      cancelled = true
      button?.replaceChildren()
    }
  }, [clientId, signIn])

  return (
    <main className="google-signin">
      <section className="google-signin__card" aria-labelledby="signin-heading">
        <p className="google-signin__brand">Adaptive Running Coach</p>
        <h1 id="signin-heading">Sign in to your coaching dashboard</h1>
        <p>Your Google account securely identifies your athlete profile and training data.</p>
        {!clientId ? (
          <p className="google-signin__error" role="alert">
            Google Sign-In is not configured. Set VITE_GOOGLE_CLIENT_ID in client/.env.local.
          </p>
        ) : (
          <div ref={buttonRef} />
        )}
        {error && (
          <p className="google-signin__error" role="alert">
            {error}
          </p>
        )}
      </section>
    </main>
  )
}

export function SignOutButton() {
  const { signOut } = useAuth()
  const [error, setError] = useState<string | null>(null)

  async function handleSignOut() {
    const succeeded = await signOut()
    setError(succeeded ? null : 'Sign out failed. Please try again.')
  }

  return (
    <>
      <button className="auth-signout" type="button" onClick={() => void handleSignOut()}>
        Sign out
      </button>
      {error && (
        <span className="google-signin__error" role="alert">
          {error}
        </span>
      )}
    </>
  )
}
