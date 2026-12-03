import type { GameSummary } from '../api/game'
import { timeControlLabel } from './timeControls'

// The text of a line in "My games" (#223), e.g. "vs alice · 5 + 0 · You won · 1 Dec" or
// "Solo · In progress · 1 Dec". Pure functions, so every case is tested without rendering anything.

const SEPARATOR = ' · '

/**
 * Returns the line for this game: who it is against, its time control (left out without one), how it stands from the
 * logged-in user's side, and the day it last changed.
 *
 * @param now the current moment: the year is only shown for a game that last changed in another year
 */
export function gameLine(game: GameSummary, now: Date): string {
  return [
    opponentLabel(game),
    game.timeControl && timeControlLabel(game.timeControl),
    resultLabel(game),
    dayLabel(new Date(game.updatedAt), now),
  ]
    .filter(Boolean)
    .join(SEPARATOR)
}

/** Who the game is against: "Solo", "vs alice", or a friend game that still waits for its second player. */
function opponentLabel(game: GameSummary): string {
  if (game.mode === 'SOLO') {
    return 'Solo'
  }
  return game.opponent === null ? 'Waiting for a friend' : `vs ${game.opponent}`
}

/**
 * How the game stands from the logged-in user's side. A solo game's owner plays both sides, so it says how the game
 * ended instead of who won.
 */
function resultLabel(game: GameSummary): string {
  const youWon = game.winner !== null && game.winner === game.yourColor
  switch (game.status) {
    case 'IN_PROGRESS':
      return 'In progress'
    case 'CHECKMATE':
      if (game.mode === 'SOLO') {
        return 'Checkmate'
      }
      return youWon ? 'You won' : 'You lost'
    case 'RESIGNED':
      return youWon ? 'You won' : 'You lost'
    case 'TIMEOUT':
      return youWon ? 'You won on time' : 'You lost on time'
    case 'STALEMATE':
      return game.mode === 'SOLO' ? 'Stalemate' : 'Draw'
    case 'DRAW_AGREED':
      return 'Draw'
    case 'LEFT':
      return 'Left'
    case 'DECLINED':
      return 'Declined'
  }
}

/**
 * The day, as "1 Dec", with the year for another year than this one: "30 Dec 2025". In the browser's time zone, the day
 * the user saw it happen.
 */
function dayLabel(day: Date, now: Date): string {
  const sameYear = day.getFullYear() === now.getFullYear()
  return new Intl.DateTimeFormat('en-GB', {
    day: 'numeric',
    month: 'short',
    year: sameYear ? undefined : 'numeric',
  }).format(day)
}
