import type { TimeControl } from '../api/game'

/**
 * The time controls a friend game can have (ADR 0018), in the order the start page offers them. A copy of the
 * server's list (`TimeControl.ALLOWED`); the server checks every time control, so one it doesn't know is refused with
 * a 400 whose detail the start page shows.
 */
export const TIME_CONTROLS: readonly TimeControl[] = [
  { minutes: 3, incrementSeconds: 2 },
  { minutes: 5, incrementSeconds: 0 },
  { minutes: 10, incrementSeconds: 0 },
  { minutes: 10, incrementSeconds: 5 },
  { minutes: 30, incrementSeconds: 0 },
]

/** A time control as the page shows it, e.g. "10 + 5": minutes per side, plus seconds added after each move. */
export function timeControlLabel({ minutes, incrementSeconds }: TimeControl): string {
  return `${minutes} + ${incrementSeconds}`
}
