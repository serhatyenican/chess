import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { ApiError, NOT_LOGGED_IN } from './ApiError'
import { jsonBody, onLoginEnded, send } from './http'

const fetchMock = vi.fn<typeof fetch>()

beforeEach(() => {
  vi.stubGlobal('fetch', fetchMock)
  fetchMock.mockResolvedValue(new Response('{}', { status: 200 }))
})

afterEach(() => {
  vi.unstubAllGlobals()
  fetchMock.mockReset()
  document.cookie = 'XSRF-TOKEN=; expires=Thu, 01 Jan 1970 00:00:00 GMT'
})

function sentHeaders() {
  return fetchMock.mock.calls[0][1]?.headers
}

/** A 401 as the server sends it, with the headers and problem type it has (checked with curl). */
function respondWith401(problem: object, headers: Record<string, string> = {}) {
  fetchMock.mockResolvedValue(new Response(JSON.stringify({ status: 401, ...problem }),
    { status: 401, headers: { 'Content-Type': 'application/problem+json', ...headers } }))
}

function respondNotLoggedIn() {
  respondWith401({ type: NOT_LOGGED_IN, title: 'Not logged in', detail: 'Log in first.' })
}

describe('send', () => {
  it.each(['POST', 'PATCH', 'DELETE'])('copies the CSRF cookie into the X-XSRF-TOKEN header on %s', async (method) => {
    document.cookie = 'XSRF-TOKEN=a1b2-c3'

    await send('/api/games', { method })

    expect(sentHeaders()).toEqual({ 'X-XSRF-TOKEN': 'a1b2-c3' })
  })

  it('keeps the other headers next to the CSRF token', async () => {
    document.cookie = 'XSRF-TOKEN=a1b2-c3'

    await send('/api/games', jsonBody('POST', { mode: 'SOLO' }))

    expect(sentHeaders()).toEqual({ 'Content-Type': 'application/json', 'X-XSRF-TOKEN': 'a1b2-c3' })
  })

  it('sends no CSRF token on GET, which changes nothing', async () => {
    document.cookie = 'XSRF-TOKEN=a1b2-c3'

    await send('/api/games/1')

    expect(sentHeaders()).toBeUndefined()
  })

  it('sends no CSRF header before the server has set the cookie', async () => {
    await send('/api/games', { method: 'POST' })

    expect(sentHeaders()).toBeUndefined()
  })

  it('resolves to nothing for 204 No Content', async () => {
    fetchMock.mockResolvedValue(new Response(null, { status: 204 }))

    await expect(send('/api/session', { method: 'DELETE' })).resolves.toBeUndefined()
  })

  it('tells the listeners that the login has ended when the server answers "Not logged in"', async () => {
    respondNotLoggedIn()
    const listener = vi.fn()
    const stopListening = onLoginEnded(listener)

    await expect(send('/api/games/1')).rejects.toMatchObject({ status: 401, title: 'Not logged in', type: NOT_LOGGED_IN })

    expect(listener).toHaveBeenCalledOnce()
    stopListening()
  })

  // Until v4 · M2: a logged-in user who watches a friend game has no player token for it (ADR 0015).
  it('leaves the login alone on a 401 for a missing player token', async () => {
    respondWith401({ title: 'Not a player', detail: 'Only the players of game 1 may change it. Send your player token.' },
      { 'WWW-Authenticate': 'Bearer' })
    const listener = vi.fn()
    const stopListening = onLoginEnded(listener)

    await expect(send('/api/games/1/moves', { method: 'POST' })).rejects.toMatchObject({ status: 401, type: null })

    expect(listener).not.toHaveBeenCalled()
    stopListening()
  })

  it('keeps "Not logged in" to itself when it is an answer, such as who is logged in', async () => {
    respondNotLoggedIn()
    const listener = vi.fn()
    const stopListening = onLoginEnded(listener)

    await expect(send('/api/session', {}, { loginEnds: false })).rejects.toBeInstanceOf(ApiError)

    expect(listener).not.toHaveBeenCalled()
    stopListening()
  })
})
