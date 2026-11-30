import { screen, waitFor } from '@testing-library/react'
import { afterEach, describe, expect, it, vi } from 'vitest'
import type { Game } from '../api/game'
import { getGame, joinGame } from '../api/games'
import { topLeftSquare } from '../test/board'
import { FRIEND_GAME_WAITING, GAME_LEFT, NEW_GAME } from '../test/games'
import { liveGame } from '../test/liveGame'
import { renderAt } from '../test/renderAt'

// Whether the players have the game open, as the game page shows it (ADR 0016): a player sees their opponent's
// state, a watcher both, and nobody sees any in a solo game, while a friend game waits, or once it has ended.

vi.mock('../api/games')

afterEach(() => {
  vi.resetAllMocks()
  vi.restoreAllMocks()
})

/** Both players have joined, White to move. */
const FULL: Game = { ...FRIEND_GAME_WAITING, version: 1, waitingForOpponent: false, legalMoves: ['e2e4'] }

async function openGame(game: Game) {
  vi.mocked(getGame).mockResolvedValue(game)
  const rendered = renderAt(`/games/${game.id}`)
  await waitFor(() => expect(topLeftSquare()).not.toBeNull())
  return rendered
}

/** The presence lines on the page, top to bottom, e.g. ["Black · online"]. */
function presenceLines(): string[] {
  return screen.queryAllByText(/^(White|Black) · (online|offline)$/).map((line) => line.textContent ?? '')
}

describe('a player', () => {
  it('sees whether their opponent is online, above the board, and not their own state', async () => {
    await openGame({ ...FULL, yourColor: 'WHITE' })

    liveGame.pushPresence({ whiteOnline: true, blackOnline: false })
    expect(presenceLines()).toEqual(['Black · offline'])

    liveGame.pushPresence({ whiteOnline: true, blackOnline: true })
    expect(presenceLines()).toEqual(['Black · online'])
  })

  it('sees nothing until the server has said who is online, and nothing while the connection is lost', async () => {
    await openGame({ ...FULL, yourColor: 'BLACK' })
    expect(presenceLines()).toEqual([])

    liveGame.pushPresence({ whiteOnline: true, blackOnline: true })
    expect(presenceLines()).toEqual(['White · online'])

    liveGame.drop()
    expect(presenceLines()).toEqual([])
  })

  it('connects again after joining, so the server learns their new token', async () => {
    const { user } = await openGame({ ...FRIEND_GAME_WAITING, yourColor: null })
    vi.mocked(joinGame).mockResolvedValue({ ...FULL, yourColor: 'BLACK' })
    expect(liveGame.connectionsOpened()).toBe(1)

    await user.click(screen.getByRole('button', { name: 'Join game' }))

    expect(await screen.findByText('You play Black.')).toBeInTheDocument()
    expect(liveGame.connectionsOpened()).toBe(2)
    expect(liveGame.watchedGameId()).toBe(FULL.id)
  })
})

describe('a watcher', () => {
  it("sees both players' states, each next to their own side of the board", async () => {
    await openGame({ ...FULL, yourColor: null })

    liveGame.pushPresence({ whiteOnline: false, blackOnline: true })

    // The board shows White at the bottom, so Black's line comes first.
    expect(presenceLines()).toEqual(['Black · online', 'White · offline'])
  })
})

describe('nobody sees who is online', () => {
  it.each<[string, Game]>([
    ['in a solo game', NEW_GAME],
    ['while a friend game waits for its second player', FRIEND_GAME_WAITING],
    ['once a friend game has ended', { ...GAME_LEFT, mode: 'FRIEND', yourColor: 'WHITE' }],
  ])('%s', async (_case, game) => {
    await openGame(game)

    liveGame.pushPresence({ whiteOnline: true, blackOnline: true })

    expect(presenceLines()).toEqual([])
  })
})
