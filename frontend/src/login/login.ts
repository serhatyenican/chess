import { createContext, useContext } from 'react'
import type { User } from '../api/user'

/**
 * Who is logged in, for every component below LoginProvider. In Java terms, a bean scoped to the browser tab: a
 * component asks for it with `useLogin()` instead of getting it passed down, and re-renders when it changes.
 */
export type Login = {
  /** The logged-in user, or null if nobody is. */
  user: User | null
  /**
   * True after the user logged out themselves, false after the login ended by itself (or before any login). After
   * a logout, the login page doesn't send them back to the page they were on.
   */
  loggedOutByUser: boolean
  /** Call after the server logged a user in (login or sign-up). */
  loggedIn: (user: User) => void
  /** Call after the server logged the user out. */
  loggedOut: () => void
}

export const LoginContext = createContext<Login | null>(null)

export function useLogin(): Login {
  const login = useContext(LoginContext)
  if (login === null) {
    throw new Error('useLogin() needs a LoginProvider above it')
  }
  return login
}
