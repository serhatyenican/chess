import type { Color, Game } from '../api/game'

/** The position every game starts from: the board after ply 0. */
export const STARTING_FEN = 'rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1'

/**
 * Returns the game as the board draws it after this ply, for looking back at an earlier move (#235): that move's
 * position, its highlight, and whether it gave check, read from its SAN ("+" or "#"). Ply 0 is the starting position.
 * The position comes from the server (#233), so the browser needs no rules of its own. There are no moves to play: the
 * board takes none while it shows the past.
 */
export function positionAfter(game: Game, ply: number): Game {
  const move = ply > 0 ? game.moves[ply - 1] : undefined
  const fen = move?.fen ?? STARTING_FEN
  return {
    ...game,
    fen,
    sideToMove: sideToMoveOf(fen),
    check: move ? /[+#]$/.test(move.san) : false,
    lastMove: move?.uci ?? null,
    legalMoves: [],
  }
}

/** The side to move, the FEN's second field: "w" or "b". */
function sideToMoveOf(fen: string): Color {
  return fen.split(' ')[1] === 'b' ? 'BLACK' : 'WHITE'
}
