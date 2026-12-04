import { act, screen } from '@testing-library/react'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { ApiError, NOT_LOGGED_IN } from './api/ApiError'
import { getGame, listGames, listInvites, listOpponents } from './api/games'
import { send } from './api/http'
import { getSession, logIn, logOut, signUp } from './api/session'
import { NEW_GAME, NO_GAMES } from './test/games'
import { renderAt, TEST_USER } from './test/renderAt'

// Everything needs login (ADR 0019, #201): the login and sign-up pages, and what happens around them.

vi.mock('./api/games')
vi.mock('./api/session')

const GAME_LINK = `/games/${NEW_GAME.id}`

beforeEach(() => {
  vi.mocked(getGame).mockResolvedValue(NEW_GAME)
  vi.mocked(listGames).mockResolvedValue(NO_GAMES)
  vi.mocked(listOpponents).mockResolvedValue([])
  vi.mocked(listInvites).mockResolvedValue([])
})

afterEach(() => {
  vi.resetAllMocks()
  vi.unstubAllGlobals()
})

async function fillIn(user: ReturnType<typeof renderAt>['user'], username: string, password: string) {
  await user.type(screen.getByLabelText('Username'), username)
  await user.type(screen.getByLabelText('Password'), password)
}

describe('login', () => {
  it('sends a logged-out visitor of a game link to the login page, and back to the game after logging in', async () => {
    vi.mocked(logIn).mockResolvedValue(TEST_USER)
    const { user } = renderAt(GAME_LINK, { loggedIn: null })

    expect(screen.getByRole('heading', { name: 'Log in' })).toBeInTheDocument()
    expect(getGame).not.toHaveBeenCalled()

    await fillIn(user, 'serhat', 'secret password')
    await user.click(screen.getByRole('button', { name: 'Log in' }))

    expect(await screen.findByText('White to move')).toBeInTheDocument()
    expect(logIn).toHaveBeenCalledWith('serhat', 'secret password')
    expect(getGame).toHaveBeenCalledWith(NEW_GAME.id)
    // "Logged in as" is a part of its own, which a phone hides from sight (#272): the whole line is its parent.
    expect(screen.getByText(/Logged in as/).parentElement).toHaveTextContent('Logged in as serhat')
  })

  it('shows why the server refused a login, and lets the user try again', async () => {
    vi.mocked(logIn)
      .mockRejectedValueOnce(new ApiError(401, 'Login failed', 'Wrong username or password.'))
      .mockResolvedValueOnce(TEST_USER)
    const { user } = renderAt('/', { loggedIn: null })

    await fillIn(user, 'serhat', 'wrong password')
    await user.click(screen.getByRole('button', { name: 'Log in' }))

    expect(await screen.findByRole('alert')).toHaveTextContent('Wrong username or password.')

    await user.clear(screen.getByLabelText('Password'))
    await user.type(screen.getByLabelText('Password'), 'secret password')
    await user.click(screen.getByRole('button', { name: 'Log in' }))

    expect(await screen.findByRole('button', { name: 'Play solo' })).toBeInTheDocument()
  })

  it('signs up from the login page, and still returns to the game link', async () => {
    vi.mocked(signUp).mockResolvedValue(TEST_USER)
    const { user } = renderAt(GAME_LINK, { loggedIn: null })

    await user.click(screen.getByRole('link', { name: 'Sign up' }))
    expect(screen.getByRole('heading', { name: 'Sign up' })).toBeInTheDocument()

    await fillIn(user, 'serhat', 'secret password')
    await user.click(screen.getByRole('button', { name: 'Sign up' }))

    expect(await screen.findByText('White to move')).toBeInTheDocument()
    expect(signUp).toHaveBeenCalledWith('serhat', 'secret password')
  })

  it('tells the rules for a new account at their fields, where screen readers read them', () => {
    renderAt('/signup', { loggedIn: null })

    expect(screen.getByLabelText('Username')).toHaveAccessibleDescription(/3–20 letters/)
    expect(screen.getByLabelText('Password')).toHaveAccessibleDescription(/at least 8 characters/i)
  })

  it('shows why the server refused a sign-up', async () => {
    vi.mocked(signUp).mockRejectedValue(new ApiError(409, 'Username taken', 'The username serhat is taken.'))
    const { user } = renderAt('/signup', { loggedIn: null })

    await fillIn(user, 'serhat', 'secret password')
    await user.click(screen.getByRole('button', { name: 'Sign up' }))

    expect(await screen.findByRole('alert')).toHaveTextContent('The username serhat is taken.')
  })

  it('sends a logged-in user from the login page to the start page', () => {
    renderAt('/login')

    expect(screen.getByRole('button', { name: 'Play solo' })).toBeInTheDocument()
  })

  it('logs out, back to the login page, which then leads to the start page instead of the last page', async () => {
    vi.mocked(logOut).mockResolvedValue()
    vi.mocked(logIn).mockResolvedValue(TEST_USER)
    const { user } = renderAt(GAME_LINK)
    await screen.findByText('White to move')

    await user.click(screen.getByRole('button', { name: 'Log out' }))

    expect(await screen.findByRole('heading', { name: 'Log in' })).toBeInTheDocument()
    expect(logOut).toHaveBeenCalledOnce()
    expect(screen.queryByText(/Logged in as/)).not.toBeInTheDocument()

    await fillIn(user, 'serhat', 'secret password')
    await user.click(screen.getByRole('button', { name: 'Log in' }))

    expect(await screen.findByRole('button', { name: 'Play solo' })).toBeInTheDocument()
  })

  it('stays logged in when logging out fails, and says why', async () => {
    vi.mocked(logOut).mockRejectedValue(ApiError.network(new TypeError('Failed to fetch')))
    const { user } = renderAt('/')

    await user.click(screen.getByRole('button', { name: 'Log out' }))

    expect(await screen.findByRole('alert')).toHaveTextContent('Could not reach the server.')
    expect(screen.getByText(/Logged in as/)).toBeInTheDocument()
  })
})

describe('when the app starts', () => {
  it('asks the server who is logged in, and opens the page', async () => {
    vi.mocked(getSession).mockResolvedValue(TEST_USER)

    renderAt(GAME_LINK, { loggedIn: 'ask' })

    expect(screen.getByText('Loading…')).toBeInTheDocument()
    expect(await screen.findByText('White to move')).toBeInTheDocument()
  })

  it('asks the server who is logged in, and shows the login page if nobody is', async () => {
    vi.mocked(getSession).mockResolvedValue(null)

    renderAt(GAME_LINK, { loggedIn: 'ask' })

    expect(await screen.findByRole('heading', { name: 'Log in' })).toBeInTheDocument()
  })

  it('says so when the server can\'t be reached', async () => {
    vi.mocked(getSession).mockRejectedValue(ApiError.network(new TypeError('Failed to fetch')))

    renderAt('/', { loggedIn: 'ask' })

    expect(await screen.findByRole('alert')).toHaveTextContent('Could not reach the server.')
  })
})

describe('an ended login', () => {
  it('sends the user to the login page, and back after logging in again', async () => {
    vi.mocked(logIn).mockResolvedValue(TEST_USER)
    const { user } = renderAt(GAME_LINK)
    await screen.findByText('White to move')

    // Any request answered with "Not logged in" ends the login, for example after 30 days without a visit.
    const notLoggedIn = { type: NOT_LOGGED_IN, title: 'Not logged in', detail: 'Log in first.', status: 401 }
    vi.stubGlobal('fetch', vi.fn<typeof fetch>().mockResolvedValue(new Response(JSON.stringify(notLoggedIn),
      { status: 401, headers: { 'Content-Type': 'application/problem+json' } })))
    await act(() => send('/api/games/1').catch(() => {}))

    expect(await screen.findByRole('heading', { name: 'Log in' })).toBeInTheDocument()

    await fillIn(user, 'serhat', 'secret password')
    await user.click(screen.getByRole('button', { name: 'Log in' }))

    expect(await screen.findByText('White to move')).toBeInTheDocument()
  })
})
