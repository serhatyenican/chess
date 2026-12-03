import { describe, expect, it } from 'vitest'
import type { Game, PlayedMove } from '../api/game'
import { GAME_AFTER_E4 } from '../test/games'
import { STARTING_FEN, positionAfter } from './history'

const AFTER_E5 = 'rnbqkbnr/pppp1ppp/8/4p3/4P3/8/PPPP1PPP/RNBQKBNR w KQkq e6 0 2'
const AFTER_QH5 = 'rnbqkbnr/ppppp1pp/5p2/7Q/4P3/8/PPPP1PPP/RNB1KBNR b KQkq - 1 2'

const E5: PlayedMove = { ply: 2, uci: 'e7e5', san: 'e5', fen: AFTER_E5 }

/** After 1. e4 e5, as the server sends it: White to move, with its legal moves. */
const GAME: Game = { ...GAME_AFTER_E4, moves: [...GAME_AFTER_E4.moves, E5], fen: AFTER_E5, sideToMove: 'WHITE' }

describe('positionAfter', () => {
  it('shows the starting position before the first move, without a last move', () => {
    expect(positionAfter(GAME, 0)).toMatchObject({
      fen: STARTING_FEN,
      sideToMove: 'WHITE',
      check: false,
      lastMove: null,
      legalMoves: [],
    })
  })

  it('shows the position after a move, highlights that move and offers no moves to play', () => {
    expect(positionAfter(GAME, 1)).toMatchObject({
      fen: GAME_AFTER_E4.fen,
      sideToMove: 'BLACK',
      check: false,
      lastMove: 'e2e4',
      legalMoves: [],
    })
  })

  it.each(['Qh5+', 'Qh5#'])('says the king is in check after %s', (san) => {
    const game: Game = { ...GAME, moves: [{ ply: 1, uci: 'd1h5', san, fen: AFTER_QH5 }] }

    expect(positionAfter(game, 1).check).toBe(true)
  })

  it('keeps the rest of the game, such as its status and players', () => {
    const shown = positionAfter({ ...GAME, status: 'RESIGNED', winner: 'BLACK' }, 1)

    expect(shown).toMatchObject({ id: GAME.id, status: 'RESIGNED', winner: 'BLACK', moves: GAME.moves })
  })
})
