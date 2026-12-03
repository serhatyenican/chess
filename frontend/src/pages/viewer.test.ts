import { describe, expect, it } from 'vitest'
import type { Game } from '../api/game'
import { FRIEND_GAME_WAITING, GAME_AFTER_E4, GAME_CHECKMATE, NEW_GAME } from '../test/games'
import { boardSide, canMoveNow, canUndo, drawOfferView, endAction, presenceShown, viewerOf } from './viewer'

/** A friend game with both players, as White, its creator, sees it. */
const FULL: Game = {
  ...FRIEND_GAME_WAITING,
  waitingForOpponent: false,
  blackPlayer: 'friend',
  legalMoves: ['e2e4'],
}

/** A friend game that waits for its invited user, as that user sees it before joining. */
const INVITED: Game = { ...FRIEND_GAME_WAITING, invitedUser: 'serhat', yourColor: null, youPlay: false }

describe('viewerOf', () => {
  it.each<[string, Game, ReturnType<typeof viewerOf>]>([
    ['their own solo game', NEW_GAME, { kind: 'solo' }],
    ['a player of a friend game', { ...FULL, yourColor: 'BLACK' }, { kind: 'player', color: 'BLACK' }],
    ['the creator while waiting', FRIEND_GAME_WAITING, { kind: 'player', color: 'WHITE' }],
    ['the invited user while it waits', INVITED, { kind: 'invited' }],
    ['the invited user after declining', { ...INVITED, status: 'DECLINED' }, { kind: 'invited' }],
  ])('sees %s', (_case, game, viewer) => {
    expect(viewerOf(game)).toEqual(viewer)
  })

  it("refuses someone else's solo game, which the server never shows them (ADR 0021)", () => {
    expect(() => viewerOf({ ...NEW_GAME, youPlay: false })).toThrow()
  })
})

describe('what a viewer may do', () => {
  it("shows a player the board from their own side, everyone else from White's", () => {
    expect(boardSide({ kind: 'player', color: 'BLACK' })).toBe('BLACK')
    expect(boardSide({ kind: 'solo' })).toBe('WHITE')
    expect(boardSide({ kind: 'invited' })).toBe('WHITE')
  })

  it('lets a player move only on their own turn', () => {
    expect(canMoveNow({ kind: 'player', color: 'WHITE' }, FULL)).toBe(true)
    expect(canMoveNow({ kind: 'player', color: 'BLACK' }, FULL)).toBe(false)
  })

  it("lets a solo game's owner move, and not the invited user", () => {
    expect(canMoveNow({ kind: 'solo' }, NEW_GAME)).toBe(true)
    expect(canMoveNow({ kind: 'invited' }, INVITED)).toBe(false)
  })
})

describe('endAction', () => {
  it.each<[string, ReturnType<typeof viewerOf>, Game, ReturnType<typeof endAction>]>([
    ['the owner of a solo game', { kind: 'solo' }, NEW_GAME, 'leave'],
    ['the creator while the game waits', { kind: 'player', color: 'WHITE' }, FRIEND_GAME_WAITING, 'cancel'],
    ['a player once both are there', { kind: 'player', color: 'BLACK' }, FULL, 'resign'],
    ['the invited user, who declines instead', { kind: 'invited' }, INVITED, null],
    ['a player once the game has ended', { kind: 'player', color: 'WHITE' }, { ...FULL, status: 'RESIGNED' }, null],
    ['the owner once a solo game has ended', { kind: 'solo' }, { ...NEW_GAME, status: 'LEFT' }, null],
  ])('decides for %s', (_case, viewer, game, action) => {
    expect(endAction(viewer, game)).toBe(action)
  })
})

describe('canUndo', () => {
  it.each<[string, ReturnType<typeof viewerOf>, Game, boolean]>([
    ['a solo game with a move', { kind: 'solo' }, GAME_AFTER_E4, true],
    ['a solo game before the first move', { kind: 'solo' }, NEW_GAME, false],
    ['a checkmated solo game', { kind: 'solo' }, GAME_CHECKMATE, true],
    ['a stalemated solo game', { kind: 'solo' }, { ...GAME_AFTER_E4, status: 'STALEMATE' }, true],
    ['a solo game that was left', { kind: 'solo' }, { ...GAME_AFTER_E4, status: 'LEFT' }, false],
    ['a player of a friend game', { kind: 'player', color: 'WHITE' }, { ...FULL, lastMove: 'e2e4' }, false],
  ])('decides for %s', (_case, viewer, game, allowed) => {
    expect(canUndo(viewer, game)).toBe(allowed)
  })
})

describe('drawOfferView', () => {
  const WHITE_PLAYER = { kind: 'player', color: 'WHITE' } as const
  const OFFERED_BY_BLACK: Game = { ...FULL, drawOfferedBy: 'BLACK' }

  it.each<[string, ReturnType<typeof viewerOf>, Game, ReturnType<typeof drawOfferView>]>([
    ['a player may offer when no offer is open', WHITE_PLAYER, FULL, { kind: 'noOffer' }],
    ['a player sees their own offer', WHITE_PLAYER, { ...FULL, drawOfferedBy: 'WHITE' }, { kind: 'yours' }],
    ['a player sees the offer to them', WHITE_PLAYER, OFFERED_BY_BLACK, { kind: 'toYou', by: 'BLACK' }],
    ['nothing in a solo game', { kind: 'solo' }, NEW_GAME, null],
    ['nothing while the game waits', WHITE_PLAYER, FRIEND_GAME_WAITING, null],
    ['nothing once the game has ended', WHITE_PLAYER, { ...FULL, status: 'DRAW_AGREED' }, null],
    ['nothing for the invited user', { kind: 'invited' }, INVITED, null],
  ])('decides that %s', (_case, viewer, game, view) => {
    expect(drawOfferView(viewer, game)).toEqual(view)
  })
})

describe('presenceShown', () => {
  it("shows a player their opponent's state", () => {
    expect(presenceShown({ kind: 'player', color: 'WHITE' }, FULL)).toEqual(['BLACK'])
    expect(presenceShown({ kind: 'player', color: 'BLACK' }, FULL)).toEqual(['WHITE'])
  })

  it.each<[string, ReturnType<typeof viewerOf>, Game]>([
    ['in a solo game', { kind: 'solo' }, NEW_GAME],
    ['to the creator while the game waits', { kind: 'player', color: 'WHITE' }, FRIEND_GAME_WAITING],
    ['to the invited user', { kind: 'invited' }, INVITED],
    ['once the game has ended', { kind: 'player', color: 'WHITE' }, { ...FULL, status: 'LEFT' }],
  ])('shows nobody %s', (_case, viewer, game) => {
    expect(presenceShown(viewer, game)).toEqual([])
  })
})
