import { ApiError } from './ApiError'
import { jsonBody, send } from './http'
import type { LogInRequest, SignUpRequest, User } from './user'

// The client for signing up, logging in and out (ADR 0019). The login itself is the session cookie, which the browser
// keeps and sends by itself; JavaScript can't read it (HttpOnly). These functions only tell the server what to do with
// it, and say who is logged in.
//
// Their 401 answers are ordinary answers, not an expired login, hence `loginEnds: false`.

const QUIET = { loginEnds: false }

/**
 * Who is logged in, or null if nobody: `GET /api/session`. Asked when the app starts. Its answer also gives the
 * browser the CSRF token's cookie, which the next change needs.
 */
export async function getSession(): Promise<User | null> {
  try {
    return await send<User>('/api/session', {}, QUIET)
  } catch (e) {
    if (e instanceof ApiError && e.status === 401) {
      return null
    }
    throw e
  }
}

/** Logs in: `POST /api/session`. A wrong username or password rejects with a 401 ApiError, the same for both. */
export function logIn(username: string, password: string): Promise<User> {
  return send('/api/session', jsonBody('POST', { username, password } satisfies LogInRequest), QUIET)
}

/** Creates an account and logs it in: `POST /api/users`. A taken username rejects with a 409 ApiError. */
export function signUp(username: string, password: string): Promise<User> {
  return send('/api/users', jsonBody('POST', { username, password } satisfies SignUpRequest), QUIET)
}

/** Logs out: `DELETE /api/session`. Nobody being logged in any more (401) counts as done. */
export async function logOut(): Promise<void> {
  try {
    await send<void>('/api/session', { method: 'DELETE' }, QUIET)
  } catch (e) {
    if (!(e instanceof ApiError && e.status === 401)) {
      throw e
    }
  }
}
