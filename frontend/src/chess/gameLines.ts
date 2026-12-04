import type { GameSummary, Invite } from '../api/game'
import { timeControlLabel } from './timeControls'

// The text of a line in "My games" (#223), e.g. "vs alice · 5 + 0 · You won · 1 Dec" or
// "Solo · In progress · 1 Dec", and of a line in the invites list (#228), e.g. "alice invited you · 5 + 0 · 1 Dec".
// Pure functions, so every case is tested without rendering anything.

const SEPARATOR = ' · '

/**
 * A line in two parts, so the page can show who it is about in bold and the details muted (#269): who, as
 * "vs alice", and the rest, as "5 + 0 · You won · 1 Dec". The details are never empty: they always end with when.
 */
export type Line = {
  who: string
  details: string
}

/** The whole line as one text, as it is read out: "vs alice · 5 + 0 · You won · 1 Dec". */
export function lineText(line: Line): string {
  return line.who + SEPARATOR + line.details
}

/**
 * Returns the line for this game: who it is against, its time control (left out without one), how it stands from the
 * logged-in user's side, and when it last changed.
 *
 * @param now the current moment: a game that changed today shows the time, one from another year the year
 */
export function gameLine(game: GameSummary, now: Date): Line {
  const details = [
    game.timeControl && timeControlLabel(game.timeControl),
    resultLabel(game),
    whenLabel(new Date(game.updatedAt), now),
  ]
  return { who: opponentLabel(game), details: details.filter(Boolean).join(SEPARATOR) }
}

/**
 * Returns the line for an invite: who invited the logged-in user, the time control (left out without one), and when
 * they were invited.
 *
 * @param now the current moment: an invite from today shows the time, one from another year the year
 */
export function inviteLine(invite: Invite, now: Date): Line {
  const details = [
    invite.timeControl && timeControlLabel(invite.timeControl),
    whenLabel(new Date(invite.invitedAt), now),
  ]
  return { who: `${invite.invitedBy} invited you`, details: details.filter(Boolean).join(SEPARATOR) }
}

/**
 * Who the game is against: "Solo", or "vs alice" for the other player. A friend game nobody joined names the user it
 * was meant for (ADR 0021): "Waiting for alice" while it waits, "vs alice" once it was declined or cancelled. Friend
 * games from before every game named its opponent (#237) have no invited user: they say "a friend".
 */
function opponentLabel(game: GameSummary): string {
  if (game.mode === 'SOLO') {
    return 'Solo'
  }
  if (game.opponent !== null) {
    return `vs ${game.opponent}`
  }
  const invited = game.invitedUser ?? 'a friend'
  return game.status === 'IN_PROGRESS' ? `Waiting for ${invited}` : `vs ${invited}`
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
      // A friend game can only be left while it waits for its opponent (ADR 0017): that cancels the invite.
      return game.mode === 'SOLO' ? 'Left' : 'Cancelled'
    case 'DECLINED':
      return 'Declined'
  }
}

/**
 * When something happened: the time for today, as "09:11", so several games of the same day can be told apart (#253);
 * otherwise the day, as "1 Dec", with the year for another year than this one: "30 Dec 2025". In the browser's time
 * zone, the day and time the user saw it happen.
 */
function whenLabel(moment: Date, now: Date): string {
  if (moment.toDateString() === now.toDateString()) {
    return new Intl.DateTimeFormat('en-GB', { hour: '2-digit', minute: '2-digit' }).format(moment)
  }
  const sameYear = moment.getFullYear() === now.getFullYear()
  return new Intl.DateTimeFormat('en-GB', {
    day: 'numeric',
    month: 'short',
    year: sameYear ? undefined : 'numeric',
  }).format(moment)
}
