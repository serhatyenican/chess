import { afterEach, describe, expect, it, vi } from 'vitest'
import type { Game } from '../api/game'
import { CHECK_STYLE, LAST_MOVE_STYLE, SELECTED_STYLE, TARGET_STYLE } from '../components/boardStyles'
import { hasMark, square } from '../test/board'
import { GAME_AFTER_CAPTURE, GAME_AFTER_E4, GAME_IN_CHECK, NEW_GAME } from '../test/games'
import { liveGame } from '../test/liveGame'
import { openGame } from '../test/openGame'

// The move played last, highlighted on the board (#177): its from and to squares, for anyone who has the game open.

vi.mock('../api/games')

afterEach(() => {
  vi.resetAllMocks()
  vi.restoreAllMocks()
})

/** Every square of the board, "a1" to "h8". */
const ALL_SQUARES = [...'abcdefgh'].flatMap((file) => [1, 2, 3, 4, 5, 6, 7, 8].map((rank) => `${file}${rank}`))

/** The squares the last move is highlighted on, out of these. */
function highlighted(...squares: string[]): string[] {
  return squares.filter((name) => hasMark(name, LAST_MOVE_STYLE))
}

describe('the last move', () => {
  it('is not shown before the first move', async () => {
    await openGame(NEW_GAME)

    expect(highlighted(...ALL_SQUARES)).toEqual([])
  })

  it('is highlighted on its from and to squares', async () => {
    await openGame(GAME_AFTER_E4)

    expect(highlighted('e2', 'e4', 'e3', 'd2')).toEqual(['e2', 'e4'])
  })

  it('moves along when a move is pushed', async () => {
    await openGame(GAME_AFTER_E4)

    const afterE5: Game = { ...GAME_AFTER_E4, version: 2, sideToMove: 'WHITE', lastMove: 'e7e5', yourColor: null }
    liveGame.push(afterE5)

    await vi.waitFor(() => expect(highlighted('e2', 'e4', 'e7', 'e5')).toEqual(['e7', 'e5']))
  })

  it('is shown together with check on the king', async () => {
    await openGame(GAME_IN_CHECK)

    expect(highlighted('d1', 'h5')).toEqual(['d1', 'h5'])
    expect(hasMark('e8', CHECK_STYLE)).toBe(true)
  })

  it('stays visible under the dot of a square the selected piece can move to', async () => {
    const { user } = await openGame(GAME_AFTER_CAPTURE)

    await user.click(square('d8'))

    expect(hasMark('d8', SELECTED_STYLE)).toBe(true)
    expect(hasMark('d5', TARGET_STYLE)).toBe(true)
    expect(hasMark('d5', LAST_MOVE_STYLE)).toBe(true)
    expect(hasMark('e4', LAST_MOVE_STYLE)).toBe(true)
  })
})
