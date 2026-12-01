import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { ApiError } from './ApiError'
import { onLoginEnded } from './http'
import { getSession, logIn, logOut, signUp } from './session'
import { TEST_USER } from '../test/renderAt'

const fetchMock = vi.fn<typeof fetch>()

beforeEach(() => {
  vi.stubGlobal('fetch', fetchMock)
})

afterEach(() => {
  vi.unstubAllGlobals()
  fetchMock.mockReset()
})

function respondWith(status: number, body?: unknown) {
  fetchMock.mockResolvedValue(new Response(body === undefined ? null : JSON.stringify(body), { status }))
}

/** An error answer as Spring sends it. */
function problem(status: number, title: string, detail: string) {
  fetchMock.mockResolvedValue(new Response(JSON.stringify({ title, detail, status }),
    { status, headers: { 'Content-Type': 'application/problem+json' } }))
}

describe('the session endpoints', () => {
  it('getSession says who is logged in', async () => {
    respondWith(200, TEST_USER)

    await expect(getSession()).resolves.toEqual(TEST_USER)
    expect(fetchMock).toHaveBeenCalledWith('/api/session', {})
  })

  it('getSession answers null when nobody is logged in', async () => {
    problem(401, 'Not logged in', 'Log in first.')

    await expect(getSession()).resolves.toBeNull()
  })

  it('logIn posts the username and password', async () => {
    respondWith(200, TEST_USER)

    await expect(logIn('serhat', 'secret password')).resolves.toEqual(TEST_USER)
    expect(fetchMock).toHaveBeenCalledWith('/api/session', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: '{"username":"serhat","password":"secret password"}',
    })
  })

  it('logIn rejects a wrong password with the server\'s reason, without ending the login', async () => {
    problem(401, 'Login failed', 'Wrong username or password.')
    const listener = vi.fn()
    const stopListening = onLoginEnded(listener)

    await expect(logIn('serhat', 'wrong')).rejects.toEqual(
      new ApiError(401, 'Login failed', 'Wrong username or password.'))

    expect(listener).not.toHaveBeenCalled()
    stopListening()
  })

  it('signUp posts the new account to the users collection', async () => {
    respondWith(201, TEST_USER)

    await expect(signUp('serhat', 'secret password')).resolves.toEqual(TEST_USER)
    expect(fetchMock.mock.calls[0][0]).toBe('/api/users')
    expect(fetchMock.mock.calls[0][1]?.method).toBe('POST')
  })

  it('logOut deletes the session', async () => {
    respondWith(204)

    await expect(logOut()).resolves.toBeUndefined()
    expect(fetchMock).toHaveBeenCalledWith('/api/session', { method: 'DELETE' })
  })

  it('logOut counts nobody being logged in any more as done', async () => {
    problem(401, 'Not logged in', 'Log in first.')

    await expect(logOut()).resolves.toBeUndefined()
  })
})
