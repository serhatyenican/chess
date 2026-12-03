import type { PlayedMove } from '../api/game'

/** One numbered line of the move list: White's move, and Black's reply once it has been played. */
export type MovePair = { white: PlayedMove; black: PlayedMove | null }

/**
 * Groups a game's moves into the pairs a move list numbers ("1. e4 e5 2. Nf3"). Every game starts from the starting
 * position, so White moves first: the moves alternate White, Black, and the last pair has no Black move while Black is
 * to move.
 */
export function movePairs(moves: PlayedMove[]): MovePair[] {
  const pairs: MovePair[] = []
  for (let i = 0; i < moves.length; i += 2) {
    pairs.push({ white: moves[i], black: moves[i + 1] ?? null })
  }
  return pairs
}
