import { screen, waitFor } from '@testing-library/react'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { ApiError } from '../api/ApiError'
import type { Game } from '../api/game'
import { getGame, listGames, listInvites, listOpponents, startGame } from '../api/games'
import { FRIEND_GAME_WAITING, NEW_GAME as GAME, NO_GAMES } from '../test/games'
import { renderAt } from '../test/renderAt'

// Replaces every function of the API module with a mock, like @MockitoBean in a Spring test.
vi.mock('../api/games')

beforeEach(() => {
  // The game page loads the game after the navigation; it stays loading, since these tests are about the start page.
  vi.mocked(getGame).mockReturnValue(new Promise(() => {}))
  vi.mocked(listGames).mockResolvedValue(NO_GAMES)
  vi.mocked(listOpponents).mockResolvedValue([])
  vi.mocked(listInvites).mockResolvedValue([])
})

/** Waits until the app has navigated to this game's page, which then asks for that game. */
async function expectGamePageOf(id: string) {
  await waitFor(() => expect(getGame).toHaveBeenCalledWith(id))
}

afterEach(() => {
  vi.resetAllMocks()
  // Puts back what vi.spyOn replaced, such as console.error.
  vi.restoreAllMocks()
})

describe('StartPage', () => {
  it('starts a solo game and opens its page', async () => {
    vi.mocked(startGame).mockResolvedValue(GAME)
    const { user } = renderAt('/')

    await user.click(screen.getByRole('button', { name: 'Play solo' }))

    // No mode, so no request body: the server starts a solo game, as in v1.
    expect(startGame).toHaveBeenCalledExactlyOnceWith({ mode: 'SOLO' })
    await expectGamePageOf(GAME.id)
  })

  it('invites the player whose username was typed, and opens the game', async () => {
    vi.mocked(startGame).mockResolvedValue(FRIEND_GAME_WAITING)
    const { user } = renderAt('/')

    // "No limit" is preselected, so no time control.
    expect(screen.getByRole('combobox', { name: 'Time control' })).toHaveDisplayValue('No limit')
    await user.type(screen.getByRole('textbox', { name: 'Username' }), 'anna')
    await user.click(screen.getByRole('button', { name: 'Invite a player' }))

    expect(startGame).toHaveBeenCalledExactlyOnceWith({ mode: 'FRIEND', opponent: 'anna' })
    await expectGamePageOf(FRIEND_GAME_WAITING.id)
  })

  it('invites a player picked from the recent opponents', async () => {
    vi.mocked(listOpponents).mockResolvedValue([{ username: 'anna' }, { username: 'bob' }])
    vi.mocked(startGame).mockResolvedValue(FRIEND_GAME_WAITING)
    const { user } = renderAt('/')

    await user.click(await screen.findByRole('button', { name: 'bob' }))
    expect(startGame).not.toHaveBeenCalled()
    await user.click(screen.getByRole('button', { name: 'Invite a player' }))

    expect(startGame).toHaveBeenCalledExactlyOnceWith({ mode: 'FRIEND', opponent: 'bob' })
  })

  it('invites with Enter in the username field', async () => {
    vi.mocked(startGame).mockResolvedValue(FRIEND_GAME_WAITING)
    const { user } = renderAt('/')

    await user.type(screen.getByRole('textbox', { name: 'Username' }), 'anna{Enter}')

    expect(startGame).toHaveBeenCalledExactlyOnceWith({ mode: 'FRIEND', opponent: 'anna' })
  })

  it('sends nothing without a username', async () => {
    const { user } = renderAt('/')

    await user.click(screen.getByRole('button', { name: 'Invite a player' }))

    expect(startGame).not.toHaveBeenCalled()
  })

  it('shows why the server refused the opponent, and lets you try again', async () => {
    vi.mocked(startGame).mockRejectedValueOnce(
      new ApiError(422, 'Unknown opponent', 'There is no user named nobody'),
    )
    const { user } = renderAt('/')
    const username = screen.getByRole('textbox', { name: 'Username' })

    await user.type(username, 'nobody')
    await user.click(screen.getByRole('button', { name: 'Invite a player' }))

    expect(await screen.findByRole('alert')).toHaveTextContent('There is no user named nobody')
    vi.mocked(startGame).mockResolvedValueOnce(FRIEND_GAME_WAITING)
    await user.clear(username)
    await user.type(username, 'anna')
    await user.click(screen.getByRole('button', { name: 'Invite a player' }))

    await expectGamePageOf(FRIEND_GAME_WAITING.id)
  })

  it('offers no limit and the five time controls', () => {
    renderAt('/')

    const options = screen.getAllByRole('option').map((option) => option.textContent)
    expect(options).toEqual(['No limit', '3 + 2', '5 + 0', '10 + 0', '10 + 5', '30 + 0'])
  })

  it('invites with the time control picked', async () => {
    vi.mocked(startGame).mockResolvedValue(FRIEND_GAME_WAITING)
    const { user } = renderAt('/')

    await user.type(screen.getByRole('textbox', { name: 'Username' }), 'anna')
    await user.selectOptions(screen.getByRole('combobox', { name: 'Time control' }), '3 + 2')
    await user.click(screen.getByRole('button', { name: 'Invite a player' }))

    expect(startGame).toHaveBeenCalledExactlyOnceWith({
      mode: 'FRIEND',
      opponent: 'anna',
      timeControl: { minutes: 3, incrementSeconds: 2 },
    })
  })

  it('invites without a limit again after picking one and going back', async () => {
    vi.mocked(startGame).mockResolvedValue(FRIEND_GAME_WAITING)
    const { user } = renderAt('/')
    const select = screen.getByRole('combobox', { name: 'Time control' })

    await user.type(screen.getByRole('textbox', { name: 'Username' }), 'anna')
    await user.selectOptions(select, '10 + 5')
    await user.selectOptions(select, 'No limit')
    await user.click(screen.getByRole('button', { name: 'Invite a player' }))

    expect(startGame).toHaveBeenCalledExactlyOnceWith({ mode: 'FRIEND', opponent: 'anna' })
  })

  it('starts a solo game without a time control, whatever is picked', async () => {
    vi.mocked(startGame).mockResolvedValue(GAME)
    const { user } = renderAt('/')

    await user.selectOptions(screen.getByRole('combobox', { name: 'Time control' }), '3 + 2')
    await user.click(screen.getByRole('button', { name: 'Play solo' }))

    expect(startGame).toHaveBeenCalledExactlyOnceWith({ mode: 'SOLO' })
    await expectGamePageOf(GAME.id)
  })

  it('disables the button while the game is being started', async () => {
    // A promise the test resolves itself, so it can look at the page while the request is still running.
    let resolve!: (game: Game) => void
    vi.mocked(startGame).mockReturnValue(new Promise((r) => (resolve = r)))
    const { user } = renderAt('/')

    await user.click(screen.getByRole('button', { name: 'Play solo' }))

    expect(screen.getByRole('button', { name: 'Play solo' })).toBeDisabled()

    resolve(GAME)

    await expectGamePageOf(GAME.id)
  })

  it('shows the error and lets you try again when starting fails', async () => {
    vi.mocked(startGame).mockRejectedValueOnce(ApiError.network(new TypeError('Failed to fetch')))
    const { user } = renderAt('/')

    await user.click(screen.getByRole('button', { name: 'Play solo' }))

    expect(await screen.findByRole('alert')).toHaveTextContent('Could not reach the server. Check that it is running.')
    expect(screen.getByRole('button', { name: 'Play solo' })).toBeEnabled()

    vi.mocked(startGame).mockResolvedValueOnce(GAME)
    await user.click(screen.getByRole('button', { name: 'Play solo' }))

    await expectGamePageOf(GAME.id)
    expect(startGame).toHaveBeenCalledTimes(2)
  })

  it('shows a general message for an unexpected error, and logs it', async () => {
    const bug = new Error('boom')
    vi.mocked(startGame).mockRejectedValue(bug)
    // Replaced, so the expected error doesn't clutter the test output.
    const consoleError = vi.spyOn(console, 'error').mockImplementation(() => {})
    const { user } = renderAt('/')

    await user.click(screen.getByRole('button', { name: 'Play solo' }))

    expect(await screen.findByRole('alert')).toHaveTextContent('Something went wrong. Please try again.')
    expect(consoleError).toHaveBeenCalledWith(bug)
  })

  it('doesn\'t log an API error, since it is expected', async () => {
    vi.mocked(startGame).mockRejectedValue(ApiError.network(new TypeError('Failed to fetch')))
    const consoleError = vi.spyOn(console, 'error').mockImplementation(() => {})
    const { user } = renderAt('/')

    await user.click(screen.getByRole('button', { name: 'Play solo' }))

    expect(await screen.findByRole('alert')).toBeInTheDocument()
    expect(consoleError).not.toHaveBeenCalled()
  })
})
