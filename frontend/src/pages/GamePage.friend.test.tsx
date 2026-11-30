import { screen, waitFor } from '@testing-library/react'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { ApiError } from '../api/ApiError'
import type { Game } from '../api/game'
import { getGame, joinGame, playMove, startGame } from '../api/games'
import { SELECTED_STYLE } from '../components/boardStyles'
import { hasMark, square, topLeftSquare } from '../test/board'
import { FRIEND_GAME_WAITING, GAME_AFTER_E4, GAME_LEFT } from '../test/games'
import { renderAt } from '../test/renderAt'

// What the game page offers each viewer of a friend game (ADR 0015): its players, someone who can still join, and
// watchers. Solo games are covered by the other GamePage tests, which stay as they were.
// The turn is matched as text, not by role: dnd-kit, which react-chessboard drags with, has hidden texts of its own.

vi.mock('../api/games')

afterEach(() => {
  vi.resetAllMocks()
  vi.restoreAllMocks()
})

/** Both players have joined, White to move. */
const FULL: Game = { ...FRIEND_GAME_WAITING, waitingForOpponent: false, legalMoves: ['e2e4', 'g1f3'] }

/** After 1. e4 in a full friend game: Black to move. */
const FULL_AFTER_E4: Game = { ...GAME_AFTER_E4, mode: 'FRIEND', waitingForOpponent: false }

async function openGame(game: Game) {
  vi.mocked(getGame).mockResolvedValue(game)
  const rendered = renderAt(`/games/${game.id}`)
  await waitFor(() => expect(topLeftSquare()).not.toBeNull())
  return rendered
}

describe('the creator while the game waits for the friend', () => {
  it('sees their color, the link to send, and a way to check whether the friend has joined', async () => {
    await openGame(FRIEND_GAME_WAITING)

    expect(screen.getByText('Waiting for your friend to join')).toBeInTheDocument()
    expect(screen.getByText('You play White.')).toBeInTheDocument()
    expect(screen.getByRole('textbox', { name: 'Send this link to your friend:' })).toHaveValue(
      `${window.location.origin}/games/${FRIEND_GAME_WAITING.id}`,
    )
    expect(screen.getByText('Reload once your friend has joined.')).toBeInTheDocument()
    expect(screen.queryByText(/(White|Black) to move/)).not.toBeInTheDocument()
  })

  it('sees the game start when they reload after the friend joined', async () => {
    const { user } = await openGame(FRIEND_GAME_WAITING)
    vi.mocked(getGame).mockResolvedValue(FULL)

    await user.click(screen.getByRole('button', { name: 'Reload' }))

    expect(await screen.findByText('Your turn')).toBeInTheDocument()
    expect(screen.queryByRole('textbox')).not.toBeInTheDocument()
  })
})

describe('someone else while the game waits', () => {
  const OPEN: Game = { ...FRIEND_GAME_WAITING, yourColor: null }

  it('can join, and then plays the other color from their side of the board', async () => {
    const { user } = await openGame(OPEN)
    expect(screen.getByText('Waiting for a second player to join')).toBeInTheDocument()
    expect(screen.queryByRole('textbox')).not.toBeInTheDocument()
    vi.mocked(joinGame).mockResolvedValue({ ...FULL, yourColor: 'BLACK' })

    await user.click(screen.getByRole('button', { name: 'Join game' }))

    expect(joinGame).toHaveBeenCalledExactlyOnceWith(OPEN.id)
    expect(await screen.findByText('You play Black.')).toBeInTheDocument()
    expect(screen.getByText("Opponent's turn")).toBeInTheDocument()
    expect(topLeftSquare()).toBe('h1')
    expect(screen.queryByRole('button', { name: 'Join game' })).not.toBeInTheDocument()
  })

  it('becomes a watcher if someone else joined first', async () => {
    const { user } = await openGame(OPEN)
    vi.mocked(joinGame).mockRejectedValue(
      new ApiError(409, 'Cannot join', `Game ${OPEN.id} already has two players`),
    )
    vi.mocked(getGame).mockResolvedValue({ ...FULL, yourColor: null })

    await user.click(screen.getByRole('button', { name: 'Join game' }))

    expect(await screen.findByRole('alert')).toHaveTextContent('already has two players')
    expect(await screen.findByText('Watching · White to move')).toBeInTheDocument()
  })

  it('cannot move or leave', async () => {
    const { user } = await openGame(OPEN)

    await user.click(square('e2'))

    expect(hasMark('e2', SELECTED_STYLE)).toBe(false)
    expect(screen.queryByRole('button', { name: 'Leave game' })).not.toBeInTheDocument()
  })
})

describe('a player', () => {
  it('moves their own pieces on their turn, with the board from their side', async () => {
    const { user } = await openGame(FULL)
    vi.mocked(playMove).mockResolvedValue({ ...FULL_AFTER_E4, yourColor: 'WHITE' })

    expect(screen.getByText('Your turn')).toBeInTheDocument()
    expect(topLeftSquare()).toBe('a8')

    await user.click(square('e2'))
    await user.click(square('e4'))

    expect(playMove).toHaveBeenCalledExactlyOnceWith(FULL.id, 'e2e4')
    expect(await screen.findByText("Opponent's turn")).toBeInTheDocument()
  })

  it("cannot move on the opponent's turn, and reloads to see the opponent's move", async () => {
    const black: Game = { ...FULL, yourColor: 'BLACK' }
    const { user } = await openGame(black)

    expect(screen.getByText("Opponent's turn")).toBeInTheDocument()
    expect(topLeftSquare()).toBe('h1')
    await user.click(square('e7'))
    expect(hasMark('e7', SELECTED_STYLE)).toBe(false)

    vi.mocked(getGame).mockResolvedValue({ ...FULL_AFTER_E4, yourColor: 'BLACK' })
    expect(screen.getByText("Reload to see your opponent's move.")).toBeInTheDocument()
    await user.click(screen.getByRole('button', { name: 'Reload' }))

    expect(await screen.findByText('Your turn')).toBeInTheDocument()
    await user.click(square('e7'))
    expect(hasMark('e7', SELECTED_STYLE)).toBe(true)
  })

  it("keeps each side's captures next to its own side of the turned board", async () => {
    await openGame({ ...FULL, yourColor: 'BLACK' })

    // Above the board the opponent's, below it their own: for Black, White's captures come first on the page.
    const rows = screen.getAllByRole('group', { name: /Captured by/ }).map((row) => row.getAttribute('aria-label'))
    expect(rows).toEqual(['Captured by White', 'Captured by Black'])
  })

  it('needs no reload on their own turn', async () => {
    await openGame(FULL)

    expect(screen.queryByRole('button', { name: 'Reload' })).not.toBeInTheDocument()
  })

  it('can leave', async () => {
    await openGame(FULL)

    expect(screen.getByRole('button', { name: 'Leave game' })).toBeInTheDocument()
  })
})

describe('a watcher', () => {
  const WATCHED: Game = { ...FULL, yourColor: null }

  it('sees that they watch, from White\'s side, and can neither move nor leave', async () => {
    const { user } = await openGame(WATCHED)

    expect(screen.getByText('Watching · White to move')).toBeInTheDocument()
    expect(topLeftSquare()).toBe('a8')
    await user.click(square('e2'))
    expect(hasMark('e2', SELECTED_STYLE)).toBe(false)
    expect(screen.queryByRole('button', { name: 'Leave game' })).not.toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Join game' })).not.toBeInTheDocument()
  })

  it("sees Black's captures above the board and White's below, as in a solo game", async () => {
    await openGame(WATCHED)

    const rows = screen.getAllByRole('group', { name: /Captured by/ }).map((row) => row.getAttribute('aria-label'))
    expect(rows).toEqual(['Captured by Black', 'Captured by White'])
  })

  it('reloads to see new moves', async () => {
    const { user } = await openGame(WATCHED)
    vi.mocked(getGame).mockResolvedValue({ ...FULL_AFTER_E4, yourColor: null })

    await user.click(screen.getByRole('button', { name: 'Reload' }))

    expect(await screen.findByText('Watching · Black to move')).toBeInTheDocument()
  })
})

describe('"New game" after a game has ended', () => {
  it.each([
    ['a friend game', 'FRIEND'],
    ['a solo game', 'SOLO'],
  ] as const)('starts another %s', async (_case, mode) => {
    const { user } = await openGame({ ...GAME_LEFT, mode })
    vi.mocked(startGame).mockReturnValue(new Promise(() => {}))

    await user.click(await screen.findByRole('button', { name: 'New game' }))

    expect(startGame).toHaveBeenCalledExactlyOnceWith(mode)
  })

  it('offers no Reload once the game has ended', async () => {
    await openGame({ ...GAME_LEFT, mode: 'FRIEND', waitingForOpponent: false })

    expect(screen.queryByRole('button', { name: 'Reload' })).not.toBeInTheDocument()
  })
})
