import { describe, expect, it } from 'vitest'
import type { PlayedMove } from '../api/game'
import { movePairs } from './movePairs'

/** A move with this ply and SAN; the other fields don't matter to the pairing. */
function move(ply: number, san: string): PlayedMove {
  return { ply, san, uci: '', fen: '' }
}

const E4 = move(1, 'e4')
const E5 = move(2, 'e5')
const NF3 = move(3, 'Nf3')
const NC6 = move(4, 'Nc6')

describe('movePairs', () => {
  it('has no pairs before the first move', () => {
    expect(movePairs([])).toEqual([])
  })

  it("puts each White move together with Black's reply", () => {
    expect(movePairs([E4, E5, NF3, NC6])).toEqual([
      { white: E4, black: E5 },
      { white: NF3, black: NC6 },
    ])
  })

  it('leaves the last pair without a Black move while Black is to move', () => {
    expect(movePairs([E4, E5, NF3])).toEqual([
      { white: E4, black: E5 },
      { white: NF3, black: null },
    ])
  })
})
