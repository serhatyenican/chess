import { describe, expect, it } from 'vitest'
import type { Game } from '../api/game'
import { FRIEND_GAME_WAITING, GAME_AFTER_E4, NEW_GAME } from '../test/games'
import { applyUpdate } from './gameUpdates'

/** A friend game with both players, as Black's page shows it. */
const SHOWN: Game = { ...FRIEND_GAME_WAITING, version: 1, waitingForOpponent: false, yourColor: 'BLACK' }

/** The same game after 1. e4, as pushed to everyone. */
const PUSHED_AFTER_E4: Game = { ...GAME_AFTER_E4, mode: 'FRIEND', version: 2, yourColor: null, youPlay: false }

describe('applyUpdate', () => {
  it('shows a newer pushed game, keeping the page own color', () => {
    const shown = applyUpdate(SHOWN, PUSHED_AFTER_E4, 'push')

    expect(shown.fen).toBe(PUSHED_AFTER_E4.fen)
    expect(shown.version).toBe(2)
    expect(shown.yourColor).toBe('BLACK')
    expect(shown.youPlay).toBe(true)
  })

  it("keeps a solo game's owner a player when a push says nobody plays", () => {
    const pushed: Game = { ...GAME_AFTER_E4, version: 1, youPlay: false }

    const shown = applyUpdate(NEW_GAME, pushed, 'push')

    expect(shown.fen).toBe(GAME_AFTER_E4.fen)
    expect(shown.youPlay).toBe(true)
  })

  it('ignores a game that is older than the one shown', () => {
    const late: Game = { ...SHOWN, version: 0, waitingForOpponent: true }

    expect(applyUpdate(SHOWN, late, 'push')).toBe(SHOWN)
    expect(applyUpdate(SHOWN, late, 'rest')).toBe(SHOWN)
  })

  it('keeps the first of two games with the same version', () => {
    const sameVersion: Game = { ...PUSHED_AFTER_E4, version: SHOWN.version }

    expect(applyUpdate(SHOWN, sameVersion, 'push')).toBe(SHOWN)
  })

  it('shows a newer REST answer with its color', () => {
    const answer: Game = { ...PUSHED_AFTER_E4, yourColor: 'BLACK', youPlay: true }

    expect(applyUpdate(SHOWN, answer, 'rest')).toEqual(answer)
  })

  it("takes the color from the join's answer when the join was pushed first", () => {
    const watching: Game = { ...FRIEND_GAME_WAITING, version: 0, yourColor: null, youPlay: false }
    const pushedJoin: Game = { ...watching, version: 1, waitingForOpponent: false }
    const joinAnswer: Game = { ...pushedJoin, yourColor: 'BLACK', youPlay: true }

    const afterPush = applyUpdate(watching, pushedJoin, 'push')
    const afterAnswer = applyUpdate(afterPush, joinAnswer, 'rest')

    expect(afterPush.yourColor).toBeNull()
    expect(afterAnswer.yourColor).toBe('BLACK')
    expect(afterAnswer.youPlay).toBe(true)
    expect(afterAnswer.waitingForOpponent).toBe(false)
  })

  it('keeps a known color when an older REST answer without one arrives', () => {
    const catchUpFromBeforeTheJoin: Game = { ...SHOWN, version: 0, yourColor: null, youPlay: false }

    expect(applyUpdate(SHOWN, catchUpFromBeforeTheJoin, 'rest')).toBe(SHOWN)
  })
})
