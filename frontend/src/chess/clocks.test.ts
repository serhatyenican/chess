import { describe, expect, it } from 'vitest'
import type { Game } from '../api/game'
import { NEW_GAME } from '../test/games'
import { formatClock, timesLeft } from './clocks'

/** A 3+2 game with Black's clock running. */
const TIMED: Game = {
  ...NEW_GAME,
  mode: 'FRIEND',
  timeControl: { minutes: 3, incrementSeconds: 2 },
  whiteTimeLeftMs: 178_000,
  blackTimeLeftMs: 175_000,
  runningClock: 'BLACK',
}

describe('timesLeft', () => {
  it('counts down only the running clock', () => {
    expect(timesLeft(TIMED, 3_000)).toEqual({ WHITE: 178_000, BLACK: 172_000 })
  })

  it('never goes below zero', () => {
    expect(timesLeft(TIMED, 200_000)).toEqual({ WHITE: 178_000, BLACK: 0 })
  })

  it('leaves both clocks as they are while neither runs', () => {
    expect(timesLeft({ ...TIMED, runningClock: null }, 3_000)).toEqual({ WHITE: 178_000, BLACK: 175_000 })
  })

  it('gives nothing for a game without a time limit', () => {
    expect(timesLeft(NEW_GAME, 3_000)).toBeNull()
  })
})

describe('formatClock', () => {
  it.each([
    [180_000, '3:00'],
    [179_999, '2:59'],
    [600_000, '10:00'],
    [1_800_000, '30:00'],
    [59_000, '0:59'],
    [10_000, '0:10'],
    [9_999, '0:09.9'],
    [7_450, '0:07.4'],
    [99, '0:00.0'],
    [0, '0:00.0'],
  ])('shows %i ms as %s', (ms, shown) => {
    expect(formatClock(ms)).toBe(shown)
  })
})
