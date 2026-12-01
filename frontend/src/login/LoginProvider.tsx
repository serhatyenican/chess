import { type ReactNode, useEffect, useState } from 'react'
import { ApiError } from '../api/ApiError'
import { onLoginEnded } from '../api/http'
import { getSession } from '../api/session'
import type { User } from '../api/user'
import { LoginContext } from './login'

type Props = {
  /**
   * Who is logged in, if already known; tests pass it. Without it, the provider asks the server (`GET /api/session`)
   * and shows nothing else until it knows.
   */
  initialUser?: User | null
  children: ReactNode
}

/**
 * Knows who is logged in, and gives it to the components below (`useLogin()`). It asks the server once when the app
 * starts, and forgets the user when a request is refused because the login has ended; the pages then send the user to
 * the login page (RequireLogin).
 */
function LoginProvider({ initialUser, children }: Props) {
  // undefined while the server hasn't answered yet.
  const [user, setUser] = useState<User | null | undefined>(initialUser)
  const [loggedOutByUser, setLoggedOutByUser] = useState(false)
  const [error, setError] = useState<string | null>(null)

  useEffect(() => {
    if (initialUser !== undefined) return
    // React runs effects twice in development (StrictMode), and a late answer must not win over a newer state.
    let current = true
    getSession()
      .then((u) => current && setUser(u))
      .catch((e: unknown) => {
        if (!current) return
        if (!(e instanceof ApiError)) console.error(e)
        setError(e instanceof ApiError ? e.detail : 'Something went wrong. Please reload the page.')
      })
    return () => {
      current = false
    }
  }, [initialUser])

  useEffect(() => onLoginEnded(() => {
    setUser(null)
    setLoggedOutByUser(false)
  }), [])

  function loggedIn(u: User) {
    setUser(u)
    setLoggedOutByUser(false)
  }

  function loggedOut() {
    setUser(null)
    setLoggedOutByUser(true)
  }

  if (error !== null) {
    return <p role="alert">{error}</p>
  }
  if (user === undefined) {
    return <p>Loading…</p>
  }
  return (
    <LoginContext value={{ user, loggedOutByUser, loggedIn, loggedOut }}>
      {children}
    </LoginContext>
  )
}

export default LoginProvider
