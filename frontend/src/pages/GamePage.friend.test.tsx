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

// What the game page offers each viewer of a friend game (ADR 0020, ADR 0021): its players and its invited user.
// Solo games are covered by the other GamePage tests, which stay as they were.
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
  it('sees whom it waits for and their own color', async () => {
    await openGame(FRIEND_GAME_WAITING)

    expect(screen.getByText('Waiting for friend to join')).toBeInTheDocument()
    expect(screen.getByText('You play White.')).toBeInTheDocument()
    expect(screen.queryByText(/(White|Black) to move/)).not.toBeInTheDocument()
  })

  it('sees the game start as soon as the friend joins', async () => {
    await openGame(FRIEND_GAME_WAITING)

    liveGame.push({ ...FULL, yourColor: null })

    expect(await screen.findByText('Your turn')).toBeInTheDocument()
  })
})

describe('the invited user (ADR 0021)', () => {
  // TEST_USER (serhat) is the invited user here; anna started the game and plays White.
  const INVITED: Game = {
    ...FRIEND_GAME_WAITING,
    whitePlayer: 'anna',
    invitedUser: 'serhat',
    yourColor: null,
    youPlay: false,
  }
  const JOINED: Game = { ...FULL, whitePlayer: 'anna', blackPlayer: 'serhat', invitedUser: 'serhat' }

  it('sees who invited them, joins, and then plays the other color from their side of the board', async () => {
    const { user } = await openGame(INVITED)
    expect(screen.getByText('anna invited you')).toBeInTheDocument()
    vi.mocked(joinGame).mockResolvedValue({ ...JOINED, yourColor: 'BLACK' })

    await user.click(screen.getByRole('button', { name: 'Join game' }))

    expect(joinGame).toHaveBeenCalledExactlyOnceWith(INVITED.id)
    expect(await screen.findByText('You play Black.')).toBeInTheDocument()
    expect(screen.getByText("Opponent's turn")).toBeInTheDocument()
    expect(topLeftSquare()).toBe('h1')
    expect(screen.queryByRole('button', { name: 'Join game' })).not.toBeInTheDocument()
  })

  it('sees the message and then plays if they already joined in another tab', async () => {
    const { user } = await openGame(INVITED)
    vi.mocked(joinGame).mockRejectedValue(
      new ApiError(409, 'Cannot join', `Game ${INVITED.id} already has two players`),
    )
    vi.mocked(getGame).mockResolvedValue({ ...JOINED, yourColor: 'BLACK' })

    await user.click(screen.getByRole('button', { name: 'Join game' }))

    expect(await screen.findByRole('alert')).toHaveTextContent('already has two players')
    expect(await screen.findByText('You play Black.')).toBeInTheDocument()
  })

  it('cannot move or leave before joining', async () => {
    const { user } = await openGame(INVITED)

    await user.click(square('e2'))

    expect(hasMark('e2', SELECTED_STYLE)).toBe(false)
    expect(screen.queryByRole('button', { name: 'Leave game' })).not.toBeInTheDocument()
  })

  it('still sees the game after declining, with its result and no buttons', async () => {
    await openGame({ ...INVITED, status: 'DECLINED' })

    expect(screen.getByText('The invitation was declined.')).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: /Join game|New game|Rematch|Invite again/ })).not.toBeInTheDocument()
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

  it('leave a free seat without a name', async () => {
    await openGame({ ...FRIEND_GAME_WAITING, whitePlayer: 'alice', invitedUser: 'bob' })

    expect(namesShown()).toEqual(['alice'])
  })

  it('are not shown to the owner of a solo game, who plays both sides', async () => {
    await openGame({ ...GAME_AFTER_E4, whitePlayer: 'alice', blackPlayer: 'alice' })

    expect(screen.queryByText('alice')).not.toBeInTheDocument()
  })
})

describe('the next game after a game has ended', () => {
  it('starts another solo game with "New game"', async () => {
    const { user } = await openGame(GAME_LEFT)
    vi.mocked(startGame).mockReturnValue(new Promise(() => {}))

    await user.click(await screen.findByRole('button', { name: 'New game' }))

    expect(startGame).toHaveBeenCalledExactlyOnceWith({ mode: 'SOLO' })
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
