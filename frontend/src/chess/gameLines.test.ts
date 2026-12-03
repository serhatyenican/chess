import { describe, expect, it } from 'vitest'
import type { GameSummary } from '../api/game'
import { gameLine } from './gameLines'

// Midday UTC, so the day is the same in every time zone the tests might run in.
const NOW = new Date('2026-12-01T12:00:00Z')

/** A 5 + 0 friend game against alice, in which the logged-in user plays White. */
const FRIEND_GAME: GameSummary = {
  id: '5b0e6f1c-2f43-4d8e-9a57-0c7c9b3a4d11',
  mode: 'FRIEND',
  opponent: 'alice',
  yourColor: 'WHITE',
  timeControl: { minutes: 5, incrementSeconds: 0 },
  status: 'IN_PROGRESS',
  winner: null,
  updatedAt: '2026-12-01T12:00:00Z',
}

/** A solo game: the owner plays both sides, without a color of their own. */
const SOLO_GAME: GameSummary = {
  ...FRIEND_GAME,
  mode: 'SOLO',
  opponent: null,
  yourColor: null,
  timeControl: null,
}

describe('gameLine', () => {
  it('describes a friend game in progress', () => {
    expect(gameLine(FRIEND_GAME, NOW)).toBe('vs alice · 5 + 0 · In progress · 1 Dec')
  })

  it('leaves out the time control of a game without a time limit', () => {
    expect(gameLine({ ...FRIEND_GAME, timeControl: null }, NOW)).toBe('vs alice · In progress · 1 Dec')
  })

  it('describes a friend game that waits for its second player', () => {
    const game: GameSummary = { ...FRIEND_GAME, opponent: null }

    expect(gameLine(game, NOW)).toBe('Waiting for a friend · 5 + 0 · In progress · 1 Dec')
  })

  it('describes a solo game in progress', () => {
    expect(gameLine(SOLO_GAME, NOW)).toBe('Solo · In progress · 1 Dec')
  })

  it.each([
    ['CHECKMATE', 'WHITE', 'You won'],
    ['CHECKMATE', 'BLACK', 'You lost'],
    ['RESIGNED', 'WHITE', 'You won'],
    ['RESIGNED', 'BLACK', 'You lost'],
    ['TIMEOUT', 'WHITE', 'You won on time'],
    ['TIMEOUT', 'BLACK', 'You lost on time'],
    ['STALEMATE', null, 'Draw'],
    ['DRAW_AGREED', null, 'Draw'],
    ['LEFT', null, 'Left'],
    ['DECLINED', null, 'Declined'],
  ] as const)('says a friend game ended in %s with winner %s as "%s"', (status, winner, result) => {
    const game: GameSummary = { ...FRIEND_GAME, status, winner }

    expect(gameLine(game, NOW)).toBe(`vs alice · 5 + 0 · ${result} · 1 Dec`)
  })

  it('says who won from my side when I play Black', () => {
    const game: GameSummary = { ...FRIEND_GAME, yourColor: 'BLACK', status: 'RESIGNED', winner: 'BLACK' }

    expect(gameLine(game, NOW)).toBe('vs alice · 5 + 0 · You won · 1 Dec')
  })

  it.each([
    ['CHECKMATE', 'WHITE', 'Checkmate'],
    ['CHECKMATE', 'BLACK', 'Checkmate'],
    ['STALEMATE', null, 'Stalemate'],
    ['LEFT', null, 'Left'],
  ] as const)('says how a solo game ended in %s with winner %s, since its owner plays both sides', (status, winner,
    result) => {
    const game: GameSummary = { ...SOLO_GAME, status, winner }

    expect(gameLine(game, NOW)).toBe(`Solo · ${result} · 1 Dec`)
  })

  it('adds the year for a game that last changed in another year', () => {
    const game: GameSummary = { ...SOLO_GAME, updatedAt: '2025-12-30T12:00:00Z' }

    expect(gameLine(game, NOW)).toBe('Solo · In progress · 30 Dec 2025')
  })
})
