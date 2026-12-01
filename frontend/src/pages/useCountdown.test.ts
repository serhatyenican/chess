import { act, renderHook } from '@testing-library/react'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import type { Game } from '../api/game'
import { NEW_GAME } from '../test/games'
import { useCountdown } from './useCountdown'

/** A 3+2 game after 1. e4: Black's clock runs. */
const BLACK_TO_MOVE: Game = {
  ...NEW_GAME,
  version: 2,
  mode: 'FRIEND',
  timeControl: { minutes: 3, incrementSeconds: 2 },
  whiteTimeLeftMs: 180_000,
  blackTimeLeftMs: 180_000,
  runningClock: 'BLACK',
}

beforeEach(() => {
  // Only the interval and performance.now, which the hook uses; React and Testing Library keep their real timers.
  vi.useFakeTimers({ toFake: ['setInterval', 'clearInterval', 'performance'] })
})

afterEach(() => {
  vi.useRealTimers()
})

function advance(ms: number) {
  // act: the interval sets state, and React should draw it before the test looks.
  act(() => vi.advanceTimersByTime(ms))
}

describe('useCountdown', () => {
  it('counts down only the running clock', () => {
    const { result } = renderHook(() => useCountdown(BLACK_TO_MOVE))

    advance(3_000)

    expect(result.current).toEqual({ WHITE: 180_000, BLACK: 177_000 })
  })

  it('starts over from the server\'s values when a new version arrives', () => {
    const { result, rerender } = renderHook((game: Game) => useCountdown(game), { initialProps: BLACK_TO_MOVE })
    advance(5_000)

    rerender({ ...BLACK_TO_MOVE, version: 3, blackTimeLeftMs: 177_000, runningClock: 'WHITE' })
    expect(result.current).toEqual({ WHITE: 180_000, BLACK: 177_000 })

    advance(1_000)
    expect(result.current).toEqual({ WHITE: 179_000, BLACK: 177_000 })
  })

  it('goes on counting when the same version arrives again, e.g. with the page\'s own color added', () => {
    const { result, rerender } = renderHook((game: Game) => useCountdown(game), { initialProps: BLACK_TO_MOVE })
    advance(2_000)

    rerender({ ...BLACK_TO_MOVE, yourColor: 'BLACK' })
    advance(1_000)

    expect(result.current).toEqual({ WHITE: 180_000, BLACK: 177_000 })
  })

  it('stops at zero and leaves ending the game to the server', () => {
    const { result } = renderHook(() => useCountdown({ ...BLACK_TO_MOVE, blackTimeLeftMs: 2_000 }))

    advance(5_000)

    expect(result.current).toEqual({ WHITE: 180_000, BLACK: 0 })
  })

  it('stays as it is while no clock runs', () => {
    const { result } = renderHook(() => useCountdown({ ...BLACK_TO_MOVE, runningClock: null }))

    advance(5_000)

    expect(result.current).toEqual({ WHITE: 180_000, BLACK: 180_000 })
    expect(vi.getTimerCount()).toBe(0)
  })

  it('gives nothing for a game without a time limit', () => {
    const { result } = renderHook(() => useCountdown(NEW_GAME))

    expect(result.current).toBeNull()
  })
})
