import { describe, expect, it } from 'vitest'
import type { Game } from '../api/game'
import { FRIEND_GAME_WAITING, NEW_GAME } from '../test/games'
import { boardSide, canLeave, canMoveNow, presenceShown, viewerOf } from './viewer'

const FULL: Game = { ...FRIEND_GAME_WAITING, waitingForOpponent: false, yourColor: null, legalMoves: ['e2e4'] }

describe('viewerOf', () => {
  it.each<[string, Game, ReturnType<typeof viewerOf>]>([
    ['a solo game', NEW_GAME, { kind: 'solo' }],
    ['a player of a friend game', { ...FULL, yourColor: 'BLACK' }, { kind: 'player', color: 'BLACK' }],
    ['the creator while waiting', FRIEND_GAME_WAITING, { kind: 'player', color: 'WHITE' }],
    ['anyone else while it waits', { ...FRIEND_GAME_WAITING, yourColor: null }, { kind: 'canJoin' }],
    ['anyone else once it is full', FULL, { kind: 'watcher' }],
    ['anyone else once it was left while waiting', { ...FRIEND_GAME_WAITING, yourColor: null, status: 'LEFT' },
      { kind: 'watcher' }],
  ])('sees %s', (_case, game, viewer) => {
    expect(viewerOf(game)).toEqual(viewer)
  })
})

describe('what a viewer may do', () => {
  it('shows a player the board from their own side, everyone else from White\'s', () => {
    expect(boardSide({ kind: 'player', color: 'BLACK' })).toBe('BLACK')
    expect(boardSide({ kind: 'solo' })).toBe('WHITE')
    expect(boardSide({ kind: 'watcher' })).toBe('WHITE')
  })

  it('lets a player move only on their own turn', () => {
    expect(canMoveNow({ kind: 'player', color: 'WHITE' }, FULL)).toBe(true)
    expect(canMoveNow({ kind: 'player', color: 'BLACK' }, FULL)).toBe(false)
  })

  it('lets anyone move in a solo game, and no one who is not a player in a friend game', () => {
    expect(canMoveNow({ kind: 'solo' }, NEW_GAME)).toBe(true)
    expect(canMoveNow({ kind: 'watcher' }, FULL)).toBe(false)
    expect(canMoveNow({ kind: 'canJoin' }, FULL)).toBe(false)
  })

  it('lets only players and solo games leave', () => {
    expect(canLeave({ kind: 'solo' })).toBe(true)
    expect(canLeave({ kind: 'player', color: 'WHITE' })).toBe(true)
    expect(canLeave({ kind: 'canJoin' })).toBe(false)
    expect(canLeave({ kind: 'watcher' })).toBe(false)
  })
})

describe('presenceShown', () => {
  it("shows a player their opponent's state", () => {
    expect(presenceShown({ kind: 'player', color: 'WHITE' }, FULL)).toEqual(['BLACK'])
    expect(presenceShown({ kind: 'player', color: 'BLACK' }, FULL)).toEqual(['WHITE'])
  })

  it("shows a watcher both players' states", () => {
    expect(presenceShown({ kind: 'watcher' }, FULL)).toEqual(['WHITE', 'BLACK'])
  })

  it.each<[string, ReturnType<typeof viewerOf>, Game]>([
    ['in a solo game', { kind: 'solo' }, NEW_GAME],
    ['to the creator while the game waits', { kind: 'player', color: 'WHITE' }, FRIEND_GAME_WAITING],
    ['to someone who can still join', { kind: 'canJoin' }, { ...FRIEND_GAME_WAITING, yourColor: null }],
    ['once the game has ended', { kind: 'watcher' }, { ...FULL, status: 'LEFT' }],
  ])('shows nobody %s', (_case, viewer, game) => {
    expect(presenceShown(viewer, game)).toEqual([])
  })
})
