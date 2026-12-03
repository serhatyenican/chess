import { screen } from '@testing-library/react'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { ApiError } from '../api/ApiError'
import type { Game } from '../api/game'
import { getGame, joinGame, playMove, startGame } from '../api/games'
import { SELECTED_STYLE } from '../components/boardStyles'
import { hasMark, square, topLeftSquare } from '../test/board'
import { FRIEND_GAME_WAITING, GAME_AFTER_E4, GAME_LEFT } from '../test/games'
import { liveGame } from '../test/liveGame'
import { openGame } from '../test/openGame'

// What the game page offers each viewer of a friend game (ADR 0015, ADR 0020): its players, someone who can still
// join, and watchers. Solo games are covered by the other GamePage tests, which stay as they were.
// The turn is matched as text, not by role: dnd-kit, which react-chessboard drags with, has hidden texts of its own.

vi.mock('../api/games')

afterEach(() => {
  vi.resetAllMocks()
  vi.restoreAllMocks()
})

/** Both players have joined, White to move, as its creator (White) sees it. */
const FULL: Game = {
  ...FRIEND_GAME_WAITING,
  version: 1,
  waitingForOpponent: false,
  blackPlayer: 'friend',
  legalMoves: ['e2e4', 'g1f3'],
}

/** After 1. e4 in a full friend game: Black to move. */
const FULL_AFTER_E4: Game = { ...GAME_AFTER_E4, version: 2, mode: 'FRIEND', waitingForOpponent: false }

describe('the creator while the game waits for the friend', () => {
  it('sees their color and the link to send', async () => {
    await openGame(FRIEND_GAME_WAITING)

    expect(screen.getByText('Waiting for your friend to join')).toBeInTheDocument()
    expect(screen.getByText('You play White.')).toBeInTheDocument()
    expect(screen.getByRole('textbox', { name: 'Send this link to your friend:' })).toHaveValue(
      `${window.location.origin}/games/${FRIEND_GAME_WAITING.id}`,
    )
    expect(screen.queryByText(/(White|Black) to move/)).not.toBeInTheDocument()
  })

  it('sees the game start as soon as the friend joins', async () => {
    await openGame(FRIEND_GAME_WAITING)

    liveGame.push({ ...FULL, yourColor: null })

    expect(await screen.findByText('Your turn')).toBeInTheDocument()
    expect(screen.queryByRole('textbox')).not.toBeInTheDocument()
  })
})

describe('a game for a named opponent while it waits (ADR 0021)', () => {
  const INVITE: Game = { ...FRIEND_GAME_WAITING, invitedUser: 'anna' }

  it('tells the creator whom it waits for, without a link to send', async () => {
    await openGame(INVITE)

    expect(screen.getByText('Waiting for anna to join')).toBeInTheDocument()
    expect(screen.queryByRole('textbox')).not.toBeInTheDocument()
  })

  it('tells the invited user who invited them, and lets them join', async () => {
    // TEST_USER (serhat) is the invited user here; anna started the game.
    const invited: Game = { ...INVITE, whitePlayer: 'anna', invitedUser: 'serhat', yourColor: null, youPlay: false }
    const { user } = await openGame(invited)
    vi.mocked(joinGame).mockResolvedValue({ ...FULL, whitePlayer: 'anna', blackPlayer: 'serhat', yourColor: 'BLACK' })

    expect(screen.getByText('anna invited you')).toBeInTheDocument()
    await user.click(screen.getByRole('button', { name: 'Join game' }))

    expect(joinGame).toHaveBeenCalledExactlyOnceWith(invited.id)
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

  it("cannot move on the opponent's turn, and sees the opponent's move as it is played", async () => {
    const black: Game = { ...FULL, yourColor: 'BLACK' }
    const { user } = await openGame(black)

    expect(screen.getByText("Opponent's turn")).toBeInTheDocument()
    expect(topLeftSquare()).toBe('h1')
    await user.click(square('e7'))
    expect(hasMark('e7', SELECTED_STYLE)).toBe(false)

    liveGame.push({ ...FULL_AFTER_E4, yourColor: null })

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

  it('can resign, but not leave', async () => {
    await openGame(FULL)

    expect(screen.getByRole('button', { name: 'Resign' })).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Leave game' })).not.toBeInTheDocument()
  })
})

describe('a watcher', () => {
  const WATCHED: Game = { ...FULL, yourColor: null }

  it('sees that they watch, from White\'s side, and can neither move nor end the game', async () => {
    const { user } = await openGame(WATCHED)

    expect(screen.getByText('Watching · White to move')).toBeInTheDocument()
    expect(topLeftSquare()).toBe('a8')
    await user.click(square('e2'))
    expect(hasMark('e2', SELECTED_STYLE)).toBe(false)
    expect(screen.queryByRole('button', { name: 'Leave game' })).not.toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Resign' })).not.toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Join game' })).not.toBeInTheDocument()
  })

  it("sees Black's captures above the board and White's below, as in a solo game", async () => {
    await openGame(WATCHED)

    const rows = screen.getAllByRole('group', { name: /Captured by/ }).map((row) => row.getAttribute('aria-label'))
    expect(rows).toEqual(['Captured by Black', 'Captured by White'])
  })

  it('sees new moves as they are played', async () => {
    await openGame(WATCHED)

    liveGame.push({ ...FULL_AFTER_E4, yourColor: null })

    expect(await screen.findByText('Watching · Black to move')).toBeInTheDocument()
  })
})

describe("the players' names", () => {
  // Names of their own, so the logged-in user's name in the page header doesn't count.
  const NAMED: Game = { ...FULL, whitePlayer: 'alice', blackPlayer: 'bob' }

  /** The names next to the board, from top to bottom. */
  function namesShown() {
    return screen.getAllByText(/^(alice|bob)$/).map((name) => name.textContent)
  }

  it('show a player their opponent above the board and themselves below it', async () => {
    await openGame({ ...NAMED, yourColor: 'BLACK' })

    expect(namesShown()).toEqual(['alice', 'bob'])
  })

  it('show a watcher both, Black above and White below', async () => {
    await openGame({ ...NAMED, yourColor: null, youPlay: false })

    expect(namesShown()).toEqual(['bob', 'alice'])
  })

  it('leave a free seat without a name', async () => {
    await openGame({ ...FRIEND_GAME_WAITING, whitePlayer: 'alice' })

    expect(namesShown()).toEqual(['alice'])
  })

  it('are not shown to the owner of a solo game, who plays both sides', async () => {
    await openGame({ ...GAME_AFTER_E4, whitePlayer: 'alice', blackPlayer: 'alice' })

    expect(screen.queryByText('alice')).not.toBeInTheDocument()
  })

  it("show someone watching another user's solo game whose game it is, once", async () => {
    await openGame({ ...GAME_AFTER_E4, whitePlayer: 'alice', blackPlayer: 'alice', youPlay: false })

    expect(namesShown()).toEqual(['alice'])
  })
})

describe('the next game after a game has ended', () => {
  it.each([
    ['a friend game someone else played', 'FRIEND'],
    ['a solo game', 'SOLO'],
  ] as const)('starts another %s with "New game"', async (_case, mode) => {
    const { user } = await openGame({ ...GAME_LEFT, mode })
    vi.mocked(startGame).mockReturnValue(new Promise(() => {}))

    await user.click(await screen.findByRole('button', { name: 'New game' }))

    // GAME_LEFT has no time limit, so neither has the new game.
    expect(startGame).toHaveBeenCalledExactlyOnceWith({ mode })
  })

  it.each([
    ['White', 'WHITE', 'friend'],
    ['Black', 'BLACK', 'serhat'],
  ] as const)('lets the player of %s invite the other player to a rematch', async (_case, yourColor, other) => {
    const played: Game = {
      ...FULL,
      whitePlayer: 'serhat',
      blackPlayer: 'friend',
      yourColor,
      status: 'RESIGNED',
      winner: 'WHITE',
      legalMoves: [],
      timeControl: { minutes: 5, incrementSeconds: 0 },
    }
    const { user } = await openGame(played)
    vi.mocked(startGame).mockReturnValue(new Promise(() => {}))

    await user.click(await screen.findByRole('button', { name: 'Rematch' }))

    expect(startGame).toHaveBeenCalledExactlyOnceWith({
      mode: 'FRIEND',
      opponent: other,
      timeControl: { minutes: 5, incrementSeconds: 0 },
    })
  })

  it('lets the creator invite the same user again after they declined', async () => {
    const declined: Game = { ...FRIEND_GAME_WAITING, invitedUser: 'anna', status: 'DECLINED' }
    const { user } = await openGame(declined)
    vi.mocked(startGame).mockReturnValue(new Promise(() => {}))

    await user.click(await screen.findByRole('button', { name: 'Invite again' }))

    expect(startGame).toHaveBeenCalledExactlyOnceWith({ mode: 'FRIEND', opponent: 'anna' })
  })
})
