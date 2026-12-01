import { ApiError, NOT_LOGGED_IN } from './ApiError'

// The one place that sends requests to our API (ADR 0019). The endpoint modules (games.ts, session.ts) call `send`
// and never `fetch` itself, so every request gets the CSRF header, and every expired login is noticed.

// RequestInit allows several forms of headers; ours are always a plain object, so a header can be added to them.
export type Init = Omit<RequestInit, 'headers'> & { headers?: Record<string, string> }

export type SendOptions = {
  /**
   * Whether a "Not logged in" answer means the login has ended, so the app asks the user to log in again. True by
   * default. The session endpoints turn it off: their 401 is an answer ("nobody is logged in"), not an expired login.
   */
  loginEnds?: boolean
}

/** The methods that change something, which the server accepts only with the CSRF token. */
const CHANGING_METHODS = ['POST', 'PUT', 'PATCH', 'DELETE']

const CSRF_COOKIE = 'XSRF-TOKEN'

/**
 * Sends the request and reads the JSON answer, or nothing for 204 No Content. Rejects with an ApiError.
 * <p>
 * A changing request carries the CSRF token: the value of the `XSRF-TOKEN` cookie, copied into the `X-XSRF-TOKEN`
 * header. Another site can make the browser send our cookies, but it can't read them, so it can't send the header.
 * The cookie is read for every request rather than kept, because logging in replaces the token.
 */
export async function send<T>(path: string, init: Init = {}, options: SendOptions = {}): Promise<T> {
  let response: Response
  try {
    response = await fetch(path, withCsrfToken(init))
  } catch (cause) {
    throw ApiError.network(cause)
  }
  if (!response.ok) {
    const error = await ApiError.fromResponse(response)
    // Only the server's "Not logged in": another 401, such as a wrong password at login, leaves the login alone.
    if (error.type === NOT_LOGGED_IN && (options.loginEnds ?? true)) {
      loginEndedListeners.forEach((listener) => listener())
    }
    throw error
  }
  if (response.status === 204) {
    return undefined as T
  }
  try {
    // Trusted, not validated: the backend is ours, and its tests pin the shape of its answers.
    return (await response.json()) as T
  } catch (cause) {
    throw ApiError.invalidBody(response, cause)
  }
}

/** A request with a JSON body. */
export function jsonBody(method: string, body: unknown): Init {
  return {
    method,
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(body),
  }
}

type Listener = () => void

const loginEndedListeners = new Set<Listener>()

/**
 * Calls the listener whenever a request is refused because the login has ended, for example after 30 days without a
 * visit. Returns the function that stops listening. In Java terms: an observer, registered by the part of
 * the app that knows who is logged in (LoginProvider), so this module doesn't need to know about React.
 */
export function onLoginEnded(listener: Listener): () => void {
  loginEndedListeners.add(listener)
  return () => loginEndedListeners.delete(listener)
}

function withCsrfToken(init: Init): Init {
  const method = (init.method ?? 'GET').toUpperCase()
  const token = CHANGING_METHODS.includes(method) ? csrfToken() : undefined
  if (token === undefined) {
    return init
  }
  return { ...init, headers: { ...init.headers, 'X-XSRF-TOKEN': token } }
}

/**
 * The CSRF token from its cookie, or undefined before the first answer from the server has set it. Then the request
 * goes without one and the server refuses it with 403, which can only happen if the very first request is a change.
 */
function csrfToken(): string | undefined {
  const cookie = document.cookie.split('; ').find((c) => c.startsWith(`${CSRF_COOKIE}=`))
  return cookie === undefined ? undefined : decodeURIComponent(cookie.substring(CSRF_COOKIE.length + 1))
}
