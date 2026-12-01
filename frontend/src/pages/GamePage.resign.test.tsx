import { screen, within } from '@testing-library/react'
import { afterEach, describe, expect, it, vi } from 'vitest'
import type { Game } from '../api/game'
import { leaveGame, resignGame } from '../api/games'
import { FRIEND_GAME_WAITING } from '../test/games'
import { liveGame } from '../test/liveGame'
import { openGame } from '../test/openGame'

// "Resign" in a friend game with both players (#165, ADR 0017): which ending button each viewer gets, the
// confirmation, and the result told from each side.

vi.mock('../api/games')

afterEach(() => {
  vi.resetAllMocks()
})

/** A friend game with both players, as White sees it: White to move. */
const FULL_AS_WHITE: Game = { ...FRIEND_GAME_WAITING, waitingForOpponent: false, legalMoves: ['e2e4', 'g1f3'] }

/** The same game after White resigned, as the server answers White. */
const WHITE_RESIGNED: Game = { ...FULL_AS_WHITE, version: 3, status: 'RESIGNED', winner: 'BLACK', legalMoves: [] }

/** The same game after Black resigned. */
const BLACK_RESIGNED: Game = { ...WHITE_RESIGNED, winner: 'WHITE' }

/** The page's button with this name, not the one in the confirmation dialog, which has the same name. */
function pageButton(name: string) {
  return screen.getAllByRole('button', { name }).find((button) => !button.closest('dialog'))!
}

function pageButtons(name: string) {
  return screen.queryAllByRole('button', { name }).filter((button) => !button.closest('dialog'))
}

function confirmation(name: string) {
  return screen.getByRole('dialog', { name })
}

describe('the ending button', () => {
  it('is "Resign" for a player once both players are there', async () => {
    await openGame(FULL_AS_WHITE)

    expect(pageButton('Resign')).toBeEnabled()
    expect(pageButtons('Leave game')).toEqual([])
  })

  it('is "Leave game" for the creator while the game waits for the friend', async () => {
    await openGame(FRIEND_GAME_WAITING)

    expect(pageButton('Leave game')).toBeEnabled()
    expect(pageButtons('Resign')).toEqual([])
  })

  it('is missing for a watcher', async () => {
    await openGame({ ...FULL_AS_WHITE, yourColor: null })

    expect(pageButtons('Resign')).toEqual([])
    expect(pageButtons('Leave game')).toEqual([])
  })

  it('turns into "Resign" when the friend joins', async () => {
    await openGame(FRIEND_GAME_WAITING)

    liveGame.push({ ...FULL_AS_WHITE, version: 1, yourColor: null })

    expect(await screen.findByRole('button', { name: 'Resign' })).toBeEnabled()
    expect(pageButtons('Leave game')).toEqual([])
  })
})

describe('resigning', () => {
  it('asks first, without resigning yet', async () => {
    const { user } = await openGame(FULL_AS_WHITE)

    await user.click(pageButton('Resign'))

    expect(within(confirmation('Resign this game?')).getByText(/Your opponent wins/)).toBeInTheDocument()
    expect(within(confirmation('Resign this game?')).getByRole('button', { name: 'Cancel' })).toHaveFocus()
    expect(resignGame).not.toHaveBeenCalled()
  })

  it('resigns on confirm, and tells the player they lost', async () => {
    const { user } = await openGame(FULL_AS_WHITE)
    vi.mocked(resignGame).mockResolvedValue(WHITE_RESIGNED)

    await user.click(pageButton('Resign'))
    await user.click(within(confirmation('Resign this game?')).getByRole('button', { name: 'Resign' }))

    expect(resignGame).toHaveBeenCalledExactlyOnceWith(FULL_AS_WHITE.id)
    expect(leaveGame).not.toHaveBeenCalled()
    expect(await screen.findByText('You resigned. Black wins.')).toBeInTheDocument()
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument()
    expect(pageButtons('Resign')).toEqual([])
  })

  it('changes nothing when cancelled', async () => {
    const { user } = await openGame(FULL_AS_WHITE)

    await user.click(pageButton('Resign'))
    await user.click(within(confirmation('Resign this game?')).getByRole('button', { name: 'Cancel' }))

    expect(screen.queryByRole('dialog')).not.toBeInTheDocument()
    expect(resignGame).not.toHaveBeenCalled()
    expect(screen.getByText('Your turn')).toBeInTheDocument()
  })

  it('closes the question when a push ends the game meanwhile', async () => {
    const { user } = await openGame(FULL_AS_WHITE)
    await user.click(pageButton('Resign'))

    // Black resigned first.
    liveGame.push({ ...BLACK_RESIGNED, yourColor: null })

    expect(await screen.findByText('Black resigned. You win!')).toBeInTheDocument()
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument()
    expect(resignGame).not.toHaveBeenCalled()
  })

  it('closes "Leave this game?" when the friend joins meanwhile', async () => {
    const { user } = await openGame(FRIEND_GAME_WAITING)
    await user.click(pageButton('Leave game'))

    liveGame.push({ ...FULL_AS_WHITE, version: 1, yourColor: null })

    expect(await screen.findByRole('button', { name: 'Resign' })).toBeInTheDocument()
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument()
    expect(leaveGame).not.toHaveBeenCalled()
  })
})

describe('the result of a resignation', () => {
  it('tells the winner, when it is pushed', async () => {
    await openGame({ ...FULL_AS_WHITE, yourColor: 'BLACK' })

    // A push never carries the receiver's color; the page keeps its own (ADR 0016).
    liveGame.push({ ...WHITE_RESIGNED, yourColor: null })

    expect(await screen.findByText('White resigned. You win!')).toBeInTheDocument()
  })

  it('tells a watcher who resigned and who won, when it is pushed', async () => {
    await openGame({ ...FULL_AS_WHITE, yourColor: null })

    liveGame.push({ ...WHITE_RESIGNED, yourColor: null })

    expect(await screen.findByText('White resigned. Black wins.')).toBeInTheDocument()
  })
})
