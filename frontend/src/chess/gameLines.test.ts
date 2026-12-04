import { describe, expect, it } from 'vitest'
import type { GameSummary, Invite } from '../api/game'
import { gameLine, inviteLine, lineText } from './gameLines'

// The day after the games below changed, so their lines show the day; the tests run in UTC (test.env.TZ in vite.config.ts).
const NOW = new Date('2026-12-02T12:00:00Z')

/** A 5 + 0 friend game against alice, in which the logged-in user plays White. */
const FRIEND_GAME: GameSummary = {
  id: '5b0e6f1c-2f43-4d8e-9a57-0c7c9b3a4d11',
  mode: 'FRIEND',
  opponent: 'alice',
  invitedUser: 'alice',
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
  invitedUser: null,
  yourColor: null,
  timeControl: null,
}

describe('gameLine', () => {
  it('describes a friend game in progress', () => {
    expect(gameLine(FRIEND_GAME, NOW)).toEqual({ who: 'vs alice', details: '5 + 0 · In progress · 1 Dec' })
  })

  it('leaves out the time control of a game without a time limit', () => {
    expect(gameLine({ ...FRIEND_GAME, timeControl: null }, NOW)).toEqual({
      who: 'vs alice',
      details: 'In progress · 1 Dec',
    })
  })

  it('names the invited user of a friend game that still waits for them', () => {
    const game: GameSummary = { ...FRIEND_GAME, opponent: null }

    expect(gameLine(game, NOW)).toEqual({ who: 'Waiting for alice', details: '5 + 0 · In progress · 1 Dec' })
  })

  it.each([
    ['DECLINED', 'Declined'],
    ['LEFT', 'Cancelled'],
  ] as const)('names the invited user of an invite that ended in %s before they joined', (status, result) => {
    const game: GameSummary = { ...FRIEND_GAME, opponent: null, status }

    expect(gameLine(game, NOW)).toEqual({ who: 'vs alice', details: `5 + 0 · ${result} · 1 Dec` })
  })

  it('says "a friend" for an open game from before every game named its opponent (#237)', () => {
    const game: GameSummary = { ...FRIEND_GAME, opponent: null, invitedUser: null, status: 'LEFT' }

    expect(gameLine(game, NOW)).toEqual({ who: 'vs a friend', details: '5 + 0 · Cancelled · 1 Dec' })
  })

  it('describes a solo game in progress', () => {
    expect(gameLine(SOLO_GAME, NOW)).toEqual({ who: 'Solo', details: 'In progress · 1 Dec' })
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
  ] as const)('says a friend game ended in %s with winner %s as "%s"', (status, winner, result) => {
    const game: GameSummary = { ...FRIEND_GAME, status, winner }

    expect(gameLine(game, NOW)).toEqual({ who: 'vs alice', details: `5 + 0 · ${result} · 1 Dec` })
  })

  it('says who won from my side when I play Black', () => {
    const game: GameSummary = { ...FRIEND_GAME, yourColor: 'BLACK', status: 'RESIGNED', winner: 'BLACK' }

    expect(gameLine(game, NOW)).toEqual({ who: 'vs alice', details: '5 + 0 · You won · 1 Dec' })
  })

  it.each([
    ['CHECKMATE', 'WHITE', 'Checkmate'],
    ['CHECKMATE', 'BLACK', 'Checkmate'],
    ['STALEMATE', null, 'Stalemate'],
    ['LEFT', null, 'Left'],
  ] as const)('says how a solo game ended in %s with winner %s, since its owner plays both sides', (status, winner,
    result) => {
    const game: GameSummary = { ...SOLO_GAME, status, winner }

    expect(gameLine(game, NOW)).toEqual({ who: 'Solo', details: `${result} · 1 Dec` })
  })

  it('shows the time instead of the day for a game that changed today', () => {
    const game: GameSummary = { ...SOLO_GAME, updatedAt: '2026-12-02T09:11:00Z' }

    expect(gameLine(game, NOW)).toEqual({ who: 'Solo', details: 'In progress · 09:11' })
  })

  it('adds the year for a game that last changed in another year', () => {
    const game: GameSummary = { ...SOLO_GAME, updatedAt: '2025-12-30T12:00:00Z' }

    expect(gameLine(game, NOW)).toEqual({ who: 'Solo', details: 'In progress · 30 Dec 2025' })
  })
})

describe('inviteLine', () => {
  const INVITE: Invite = {
    gameId: '5b0e6f1c-2f43-4d8e-9a57-0c7c9b3a4d11',
    invitedBy: 'alice',
    timeControl: { minutes: 5, incrementSeconds: 0 },
    invitedAt: '2026-12-01T12:00:00Z',
  }

  it('says who invited me, with the time control and the day', () => {
    expect(inviteLine(INVITE, NOW)).toEqual({ who: 'alice invited you', details: '5 + 0 · 1 Dec' })
  })

  it('leaves out the time control of a game without a time limit', () => {
    expect(inviteLine({ ...INVITE, timeControl: null }, NOW)).toEqual({ who: 'alice invited you', details: '1 Dec' })
  })

  it('shows the time of an invite from today', () => {
    const invite: Invite = { ...INVITE, invitedAt: '2026-12-02T08:05:00Z' }

    expect(inviteLine(invite, NOW)).toEqual({ who: 'alice invited you', details: '5 + 0 · 08:05' })
  })
})

describe('lineText', () => {
  it('joins who and the details into the line as it is read out', () => {
    const line = { who: 'vs alice', details: '5 + 0 · You won · 1 Dec' }

    expect(lineText(line)).toBe('vs alice · 5 + 0 · You won · 1 Dec')
  })
})
