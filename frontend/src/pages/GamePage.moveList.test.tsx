import { screen, within } from '@testing-library/react'
import { afterEach, describe, expect, it, vi } from 'vitest'
import type { Game, PlayedMove } from '../api/game'
import { GAME_AFTER_E4, NEW_GAME } from '../test/games'
import { liveGame } from '../test/liveGame'
import { openGame } from '../test/openGame'

// The move list next to the board (#234): the moves the server sends, numbered in pairs, the last one marked.

vi.mock('../api/games')

afterEach(() => {
  vi.resetAllMocks()
  vi.restoreAllMocks()
})

/** A move with this ply and SAN; the list shows only the SAN. */
function move(ply: number, uci: string, san: string): PlayedMove {
  return { ply, uci, san, fen: '' }
}

/** After 1. e4 e5 2. Nf3: Black to move. Only the moves matter here, not the position on the board. */
const AFTER_NF3: Game = {
  ...GAME_AFTER_E4,
  version: 3,
  moves: [...GAME_AFTER_E4.moves, move(2, 'e7e5', 'e5'), move(3, 'g1f3', 'Nf3')],
}

/** The move list, once the page shows it. */
function moveList() {
  return screen.getByRole('region', { name: 'Moves' })
}

/** The list's lines, one per pair of moves. */
function lines() {
  return within(moveList()).getAllByRole('listitem').map((line) => line.textContent)
}

/** The move the list marks as the last one. */
function markedMove() {
  return moveList().querySelector('[aria-current="step"]')?.textContent
}

describe('the move list', () => {
  it('says there are no moves before the first one', async () => {
    await openGame(NEW_GAME)

    expect(within(moveList()).getByText('No moves yet')).toBeInTheDocument()
    expect(within(moveList()).queryByRole('list')).not.toBeInTheDocument()
  })

  it('lists the moves in numbered pairs and marks the last one', async () => {
    await openGame({ ...AFTER_NF3, moves: [...AFTER_NF3.moves, move(4, 'b8c6', 'Nc6')] })

    expect(lines()).toEqual(['e4 e5', 'Nf3 Nc6'])
    expect(markedMove()).toBe('Nc6')
  })

  it("leaves Black's half of the last pair empty while Black is to move", async () => {
    await openGame(AFTER_NF3)

    expect(lines()).toEqual(['e4 e5', 'Nf3'])
    expect(markedMove()).toBe('Nf3')
  })

  it('adds a move that arrives with a live update', async () => {
    await openGame(AFTER_NF3)

    liveGame.push({ ...AFTER_NF3, version: 4, yourColor: null, moves: [...AFTER_NF3.moves, move(4, 'b8c6', 'Nc6')] })

    expect(await within(moveList()).findByText('Nc6')).toBeInTheDocument()
    expect(lines()).toEqual(['e4 e5', 'Nf3 Nc6'])
    expect(markedMove()).toBe('Nc6')
  })
})
