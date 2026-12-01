import { screen } from '@testing-library/react'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { ApiError } from '../api/ApiError'
import type { Game } from '../api/game'
import { getGame, undoMove } from '../api/games'
import { FRIEND_GAME_WAITING, GAME_AFTER_E4, GAME_CHECKMATE, NEW_GAME } from '../test/games'
import { openGame } from '../test/openGame'

// Taking back moves in a solo game (#176): the Undo button, which move it names, and what the page shows afterwards.

vi.mock('../api/games')

afterEach(() => {
  vi.resetAllMocks()
  vi.restoreAllMocks()
})

/** After 1. e4 e5: White to move, two moves played. */
const AFTER_E4_E5: Game = {
  ...GAME_AFTER_E4,
  version: 2,
  fen: 'rnbqkbnr/pppp1ppp/8/4p3/4P3/8/PPPP1PPP/RNBQKBNR w KQkq e6 0 2',
  sideToMove: 'WHITE',
  lastMove: 'e7e5',
}

function undoButton() {
  return screen.queryByRole('button', { name: 'Undo' })
}

describe('the Undo button', () => {
  it('takes back the last move and shows the game the server answers with', async () => {
    const { user } = await openGame(AFTER_E4_E5)
    vi.mocked(undoMove).mockResolvedValue({ ...GAME_AFTER_E4, version: 3 })

    await user.click(screen.getByRole('button', { name: 'Undo' }))

    expect(undoMove).toHaveBeenCalledExactlyOnceWith(AFTER_E4_E5.id, 2)
    expect(await screen.findByText('Black to move')).toBeInTheDocument()
  })

  it('names the move by its number when Black is to move too', async () => {
    const { user } = await openGame(GAME_AFTER_E4)
    vi.mocked(undoMove).mockResolvedValue({ ...NEW_GAME, version: 2 })

    await user.click(screen.getByRole('button', { name: 'Undo' }))

    expect(undoMove).toHaveBeenCalledExactlyOnceWith(GAME_AFTER_E4.id, 1)
    expect(await screen.findByText('White to move')).toBeInTheDocument()
    expect(undoButton()).not.toBeInTheDocument()
  })

  it('is disabled while the request runs, so a second click sends nothing', async () => {
    const { user } = await openGame(AFTER_E4_E5)
    vi.mocked(undoMove).mockReturnValue(new Promise(() => {}))

    await user.click(screen.getByRole('button', { name: 'Undo' }))

    expect(undoButton()).toBeDisabled()
    expect(undoMove).toHaveBeenCalledTimes(1)
  })

  it('lets a checkmated solo game go on', async () => {
    const { user } = await openGame(GAME_CHECKMATE)
    const beforeMate: Game = {
      ...NEW_GAME,
      version: 5,
      fen: 'rnbqkbnr/pppp1ppp/8/4p3/6P1/5P2/PPPPP2P/RNBQKBNR b KQkq g3 0 2',
      sideToMove: 'BLACK',
      lastMove: 'g2g4',
      legalMoves: ['d8h4'],
    }
    vi.mocked(undoMove).mockResolvedValue(beforeMate)

    await user.click(screen.getByRole('button', { name: 'Undo' }))

    expect(undoMove).toHaveBeenCalledExactlyOnceWith(GAME_CHECKMATE.id, 4)
    expect(await screen.findByText('Black to move')).toBeInTheDocument()
    expect(screen.queryByText(/Checkmate/)).not.toBeInTheDocument()
  })

  it('shows why the server refused it, and loads the game again', async () => {
    const { user } = await openGame(AFTER_E4_E5)
    vi.mocked(undoMove).mockRejectedValue(
      new ApiError(409, 'Undo not allowed', 'can only take back its last move, 3, not move 2'),
    )
    vi.mocked(getGame).mockResolvedValue({ ...AFTER_E4_E5, version: 3, lastMove: 'g1f3' })

    await user.click(screen.getByRole('button', { name: 'Undo' }))

    expect(await screen.findByRole('alert')).toHaveTextContent('can only take back its last move, 3, not move 2')
    expect(getGame).toHaveBeenLastCalledWith(AFTER_E4_E5.id)
  })

  it.each([
    ['before the first move', NEW_GAME],
    ['in a solo game that was left', { ...GAME_AFTER_E4, status: 'LEFT' } satisfies Game],
    ['in a friend game', { ...FRIEND_GAME_WAITING, waitingForOpponent: false, lastMove: 'e2e4' } satisfies Game],
  ])('is not shown %s', async (_case, game) => {
    await openGame(game)

    expect(undoButton()).not.toBeInTheDocument()
  })
})
