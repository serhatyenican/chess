import { screen, waitFor, within } from '@testing-library/react'
import { afterEach, describe, expect, it, vi } from 'vitest'
import type { Game } from '../api/game'
import { playMove } from '../api/games'
import { NEW_GAME } from '../test/games'
import { pieceOn, square } from '../test/board'
import { liveGame } from '../test/liveGame'
import { openGame } from '../test/openGame'

// Looking back at earlier moves (#235): a click on a move, the buttons under the move list or the arrow keys show the
// board after that move, and "Back to the game" returns to the game as it is now.

vi.mock('../api/games')

afterEach(() => {
  vi.resetAllMocks()
  vi.restoreAllMocks()
})

const AFTER_E4 = 'rnbqkbnr/pppppppp/8/8/4P3/8/PPPP1PPP/RNBQKBNR b KQkq e3 0 1'
const AFTER_E5 = 'rnbqkbnr/pppp1ppp/8/4p3/4P3/8/PPPP1PPP/RNBQKBNR w KQkq e6 0 2'
const AFTER_NF3 = 'rnbqkbnr/pppp1ppp/8/4p3/4P3/5N2/PPPP1PPP/RNBQKB1R b KQkq - 1 2'
const AFTER_NC6 = 'r1bqkbnr/pppp1ppp/2n5/4p3/4P3/5N2/PPPP1PPP/RNBQKB1R w KQkq - 2 3'

/** A solo game after 1. e4 e5 2. Nf3: Black to move, and its owner may move. */
const GAME: Game = {
  ...NEW_GAME,
  version: 3,
  fen: AFTER_NF3,
  sideToMove: 'BLACK',
  lastMove: 'g1f3',
  legalMoves: ['b8c6', 'g8f6'],
  moves: [
    { ply: 1, uci: 'e2e4', san: 'e4', fen: AFTER_E4 },
    { ply: 2, uci: 'e7e5', san: 'e5', fen: AFTER_E5 },
    { ply: 3, uci: 'g1f3', san: 'Nf3', fen: AFTER_NF3 },
  ],
}

/** The move the list marks as the one the board shows. */
function markedMove() {
  const list = screen.getByRole('region', { name: 'Moves' })
  return list.querySelector('[aria-current="step"]')?.textContent
}

/**
 * Waits until these squares hold these pieces ("wP", or null for an empty square): react-chessboard animates pieces
 * to their new squares, so the board shows a new position a moment after the page has.
 */
async function expectPieces(expected: Record<string, string | null>) {
  await waitFor(() => {
    Object.entries(expected).forEach(([name, piece]) => expect(pieceOn(name), name).toBe(piece))
  })
}

function backToTheGame() {
  return screen.queryByRole('button', { name: 'Back to the game' })
}

describe('looking back at earlier moves', () => {
  it('shows the board after a move that is clicked', async () => {
    const { user } = await openGame(GAME)

    await user.click(screen.getByRole('button', { name: 'e4' }))

    await expectPieces({ e4: 'wP', e5: null, f3: null })
    expect(markedMove()).toBe('e4')
    expect(backToTheGame()).toBeInTheDocument()
  })

  it('steps back and forward with the buttons, and follows the game again at the last move', async () => {
    const { user } = await openGame(GAME)

    await user.click(screen.getByRole('button', { name: 'Previous move' }))
    expect(markedMove()).toBe('e5')
    await expectPieces({ e5: 'bP', f3: null })

    await user.click(screen.getByRole('button', { name: 'First move' }))
    expect(markedMove()).toBeUndefined()
    await expectPieces({ e2: 'wP', e4: null })
    expect(screen.getByRole('button', { name: 'Previous move' })).toBeDisabled()

    await user.click(screen.getByRole('button', { name: 'Next move' }))
    expect(markedMove()).toBe('e4')

    await user.click(screen.getByRole('button', { name: 'Last move' }))
    expect(markedMove()).toBe('Nf3')
    await expectPieces({ f3: 'wN' })
    expect(backToTheGame()).not.toBeInTheDocument()
  })

  it('steps with the arrow keys', async () => {
    const { user } = await openGame(GAME)

    await user.keyboard('{ArrowLeft}{ArrowLeft}')
    expect(markedMove()).toBe('e4')

    await user.keyboard('{ArrowRight}{ArrowRight}')
    expect(markedMove()).toBe('Nf3')
    expect(backToTheGame()).not.toBeInTheDocument()
  })

  it('returns to the game as it is now with "Back to the game"', async () => {
    const { user } = await openGame(GAME)
    await user.click(screen.getByRole('button', { name: 'e4' }))

    await user.click(backToTheGame()!)

    expect(markedMove()).toBe('Nf3')
    await expectPieces({ e5: 'bP', f3: 'wN' })
    expect(backToTheGame()).not.toBeInTheDocument()
  })

  it('takes no moves while looking back, even on my own turn', async () => {
    const { user } = await openGame(GAME)
    await user.click(screen.getByRole('button', { name: 'e5' }))
    await expectPieces({ f3: null })

    await user.click(square('b8'))
    await user.click(square('c6'))

    expect(playMove).not.toHaveBeenCalled()
  })

  it("doesn't jump to a new move that arrives while looking back", async () => {
    const { user } = await openGame(GAME)
    await user.click(screen.getByRole('button', { name: 'e4' }))

    liveGame.push({
      ...GAME,
      version: 4,
      fen: AFTER_NC6,
      sideToMove: 'WHITE',
      lastMove: 'b8c6',
      yourColor: null,
      youPlay: false,
      moves: [...GAME.moves, { ply: 4, uci: 'b8c6', san: 'Nc6', fen: AFTER_NC6 }],
    })

    expect(await screen.findByRole('button', { name: 'Nc6' })).toBeInTheDocument()
    expect(markedMove()).toBe('e4')
    await expectPieces({ e4: 'wP', f3: null, c6: null })
  })

  it('follows the game again for good once the move looked at is taken back', async () => {
    const { user } = await openGame(GAME)
    await user.click(screen.getByRole('button', { name: 'e4' }))
    const pushed = { ...GAME, yourColor: null, youPlay: false }

    // Two moves taken back: e4, the move looked at, is now the newest, so the board follows the game.
    liveGame.push({ ...pushed, version: 4, fen: AFTER_E4, sideToMove: 'BLACK', moves: GAME.moves.slice(0, 1) })
    await waitFor(() => expect(backToTheGame()).not.toBeInTheDocument())
    // A new move must not bring back the view of e4.
    liveGame.push({ ...pushed, version: 5, fen: AFTER_E5, sideToMove: 'WHITE', moves: GAME.moves.slice(0, 2) })

    await waitFor(() => expect(markedMove()).toBe('e5'))
    expect(backToTheGame()).not.toBeInTheDocument()
  })

  it('leaves the arrow keys alone while a dialog is open', async () => {
    const { user } = await openGame(GAME)
    await user.click(screen.getByRole('button', { name: 'Leave game' }))
    const dialog = await screen.findByRole('dialog')

    await user.keyboard('{ArrowLeft}')

    expect(within(dialog).getByRole('button', { name: 'Leave game' })).toBeInTheDocument()
    expect(markedMove()).toBe('Nf3')
  })
})
