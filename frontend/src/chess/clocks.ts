import type { Color, Game } from '../api/game'

/** Each side's time left in milliseconds. */
export type TimesLeft = Record<Color, number>

/** Under this, a clock shows tenths of a second and turns red. */
export const LOW_TIME_MS = 10_000

/**
 * Both sides' time left, `elapsedMs` after the game arrived from the server (ADR 0018): only the running clock goes
 * down, and never below zero. Null for a game without a time limit, which has no clocks.
 */
export function timesLeft(game: Game, elapsedMs: number): TimesLeft | null {
  if (game.whiteTimeLeftMs === null || game.blackTimeLeftMs === null) {
    return null
  }
  const times: TimesLeft = { WHITE: game.whiteTimeLeftMs, BLACK: game.blackTimeLeftMs }
  if (game.runningClock !== null) {
    times[game.runningClock] = Math.max(0, times[game.runningClock] - elapsedMs)
  }
  return times
}

/**
 * A time left as a clock shows it, rounded down: "3:00", "0:42", and with tenths under ten seconds, "0:07.4".
 */
export function formatClock(ms: number): string {
  if (ms < LOW_TIME_MS) {
    const tenths = Math.floor(ms / 100)
    return `0:0${Math.floor(tenths / 10)}.${tenths % 10}`
  }
  const seconds = Math.floor(ms / 1000)
  return `${Math.floor(seconds / 60)}:${String(seconds % 60).padStart(2, '0')}`
}
