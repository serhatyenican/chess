import { screen } from '@testing-library/react'
import { afterEach, describe, expect, it, vi } from 'vitest'
import type { Game } from '../api/game'
import { getGame, joinGame } from '../api/games'
import { FRIEND_GAME_WAITING, GAME_AFTER_E4, NEW_GAME } from '../test/games'
import { liveGame } from '../test/liveGame'
import { openGame } from '../test/openGame'

// The game page while its game changes elsewhere (ADR 0016): pushed games, catching up after a (re)connect, games that
// arrive out of order, and a lost connection. The live connection is the fake from src/test/liveGame.ts.

vi.mock('../api/games')

afterEach(() => {
  vi.resetAllMocks()
  vi.restoreAllMocks()
})

/** After 1. e4, as pushed to everyone: a push never says who is looking. */
const PUSHED_AFTER_E4: Game = { ...GAME_AFTER_E4, yourColor: null, youPlay: false }

describe('the live connection', () => {
  it('watches the game the page shows, until the page goes away', async () => {
    const { user } = await openGame(NEW_GAME)
    expect(liveGame.watchedGameId()).toBe(NEW_GAME.id)

    await user.click(screen.getByRole('link', { name: 'Back to the start page' }))

    expect(liveGame.watchedGameId()).toBeUndefined()
  })

  it('shows a pushed game', async () => {
    await openGame(NEW_GAME)

    liveGame.push(PUSHED_AFTER_E4)

    expect(await screen.findByText('Black to move')).toBeInTheDocument()
  })

  it("keeps a solo game's owner its player after a push, which says nobody plays", async () => {
    await openGame(NEW_GAME)

    liveGame.push(PUSHED_AFTER_E4)

    expect(await screen.findByText('Black to move')).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Undo' })).toBeInTheDocument()
  })

  it('ignores a pushed game that is older than the one shown', async () => {
    await openGame(GAME_AFTER_E4)

    liveGame.push({ ...NEW_GAME, version: GAME_AFTER_E4.version - 1 })

    expect(screen.getByText('Black to move')).toBeInTheDocument()
  })

  it('catches up with the game when it connects', async () => {
    await openGame(NEW_GAME)
    vi.mocked(getGame).mockResolvedValue(GAME_AFTER_E4)

    liveGame.connect()

    expect(await screen.findByText('Black to move')).toBeInTheDocument()
    expect(getGame).toHaveBeenLastCalledWith(NEW_GAME.id)
  })

  it('says when the connection is lost, until it is back', async () => {
    await openGame(NEW_GAME)
    liveGame.connect()
    expect(screen.queryByText('Connection lost, reconnecting…')).not.toBeInTheDocument()

    liveGame.drop()
    // Found by text: the board's drag-and-drop library has hidden status regions of its own.
    expect(screen.getByText('Connection lost, reconnecting…')).toHaveAttribute('role', 'status')

    liveGame.connect()
    expect(screen.queryByText('Connection lost, reconnecting…')).not.toBeInTheDocument()
  })

  it('offers no Reload button', async () => {
    await openGame({ ...GAME_AFTER_E4, mode: 'FRIEND', yourColor: 'WHITE' })

    expect(screen.queryByRole('button', { name: 'Reload' })).not.toBeInTheDocument()
  })
})

describe('a player', () => {
  const BLACK: Game = { ...FRIEND_GAME_WAITING, version: 1, waitingForOpponent: false, yourColor: 'BLACK' }

  it('keeps their color when a game is pushed', async () => {
    await openGame(BLACK)

    liveGame.push({ ...PUSHED_AFTER_E4, mode: 'FRIEND', version: 2 })

    expect(await screen.findByText('Your turn')).toBeInTheDocument()
    expect(screen.getByText('You play Black.')).toBeInTheDocument()
  })

  it('becomes a player even when their join is pushed before its own answer arrives', async () => {
    // TEST_USER is the invited user of a game anna started.
    const open: Game = {
      ...FRIEND_GAME_WAITING,
      whitePlayer: 'anna',
      invitedUser: 'serhat',
      yourColor: null,
      youPlay: false,
    }
    const joined: Game = { ...open, version: 1, waitingForOpponent: false, legalMoves: ['e2e4'] }
    let answerJoin: (game: Game) => void = () => {}
    vi.mocked(joinGame).mockReturnValue(new Promise((resolve) => (answerJoin = resolve)))
    const { user } = await openGame(open)

    await user.click(screen.getByRole('button', { name: 'Join game' }))
    liveGame.push(joined)
    // The push says nobody's color, so until the answer arrives the page doesn't know this user plays Black.
    expect(await screen.findByText('White to move')).toBeInTheDocument()

    answerJoin({ ...joined, yourColor: 'BLACK' })

    expect(await screen.findByText('You play Black.')).toBeInTheDocument()
    expect(screen.getByText("Opponent's turn")).toBeInTheDocument()
  })
})
