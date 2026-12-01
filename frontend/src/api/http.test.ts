import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { ApiError } from './ApiError'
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

function respondWith401() {
  fetchMock.mockResolvedValue(new Response(JSON.stringify({ title: 'Not logged in', detail: 'Log in first.' }),
    { status: 401, headers: { 'Content-Type': 'application/problem+json' } }))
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

  it('tells the listeners that the login has ended on a 401', async () => {
    respondWith401()
    const listener = vi.fn()
    const stopListening = onLoginEnded(listener)

    await expect(send('/api/games/1')).rejects.toEqual(new ApiError(401, 'Not logged in', 'Log in first.'))

    expect(listener).toHaveBeenCalledOnce()
    stopListening()
  })

  it('keeps a 401 to itself when it is an answer, such as a wrong password', async () => {
    respondWith401()
    const listener = vi.fn()
    const stopListening = onLoginEnded(listener)

    await expect(send('/api/session', { method: 'POST' }, { loginEnds: false })).rejects.toBeInstanceOf(ApiError)

    expect(listener).not.toHaveBeenCalled()
    stopListening()
  })
})
