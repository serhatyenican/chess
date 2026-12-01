import { describe, expect, it } from 'vitest'
import type { Game } from '../api/game'
import { FRIEND_GAME_WAITING, GAME_AFTER_E4, GAME_CHECKMATE, NEW_GAME } from '../test/games'
import { boardSide, canMoveNow, canUndo, drawOfferView, endAction, presenceShown, viewerOf } from './viewer'

/** A friend game with both players, as someone who doesn't play it sees it. */
const FULL: Game = {
  ...FRIEND_GAME_WAITING,
  waitingForOpponent: false,
  yourColor: null,
  youPlay: false,
  legalMoves: ['e2e4'],
}

/** A friend game that waits for its second player, as someone other than its creator sees it. */
const WAITING_FOR_SOMEONE: Game = { ...FRIEND_GAME_WAITING, yourColor: null, youPlay: false }

/** Someone else's solo game. */
const OTHERS_SOLO_GAME: Game = { ...NEW_GAME, youPlay: false }

describe('viewerOf', () => {
  it.each<[string, Game, ReturnType<typeof viewerOf>]>([
    ['their own solo game', NEW_GAME, { kind: 'solo' }],
    ["someone else's solo game", OTHERS_SOLO_GAME, { kind: 'watcher' }],
    ['a player of a friend game', { ...FULL, yourColor: 'BLACK', youPlay: true }, { kind: 'player', color: 'BLACK' }],
    ['the creator while waiting', FRIEND_GAME_WAITING, { kind: 'player', color: 'WHITE' }],
    ['anyone else while it waits', WAITING_FOR_SOMEONE, { kind: 'canJoin' }],
    ['anyone else once it is full', FULL, { kind: 'watcher' }],
    ['anyone else once it was left while waiting', { ...WAITING_FOR_SOMEONE, status: 'LEFT' }, { kind: 'watcher' }],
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

  it("lets a solo game's owner move, and no one who is not a player", () => {
    expect(canMoveNow({ kind: 'solo' }, NEW_GAME)).toBe(true)
    expect(canMoveNow(viewerOf(OTHERS_SOLO_GAME), OTHERS_SOLO_GAME)).toBe(false)
    expect(canMoveNow({ kind: 'watcher' }, FULL)).toBe(false)
    expect(canMoveNow({ kind: 'canJoin' }, FULL)).toBe(false)
  })

})

describe('endAction', () => {
  it.each<[string, ReturnType<typeof viewerOf>, Game, ReturnType<typeof endAction>]>([
    ['the owner of a solo game', { kind: 'solo' }, NEW_GAME, 'leave'],
    ["someone watching another's solo game", { kind: 'watcher' }, OTHERS_SOLO_GAME, null],
    ['the creator while the game waits', { kind: 'player', color: 'WHITE' }, FRIEND_GAME_WAITING, 'leave'],
    ['a player once both are there', { kind: 'player', color: 'BLACK' }, FULL, 'resign'],
    ['someone who can still join', { kind: 'canJoin' }, WAITING_FOR_SOMEONE, null],
    ['a watcher', { kind: 'watcher' }, FULL, null],
    ['a player once the game has ended', { kind: 'player', color: 'WHITE' }, { ...FULL, status: 'RESIGNED' }, null],
    ['the owner once a solo game has ended', { kind: 'solo' }, { ...NEW_GAME, status: 'LEFT' }, null],
  ])('decides for %s', (_case, viewer, game, action) => {
    expect(endAction(viewer, game)).toBe(action)
  })
})

describe('canUndo', () => {
  it.each<[string, ReturnType<typeof viewerOf>, Game, boolean]>([
    ['a solo game with a move', { kind: 'solo' }, GAME_AFTER_E4, true],
    ["someone else's solo game with a move", { kind: 'watcher' }, { ...GAME_AFTER_E4, youPlay: false }, false],
    ['a solo game before the first move', { kind: 'solo' }, NEW_GAME, false],
    ['a checkmated solo game', { kind: 'solo' }, GAME_CHECKMATE, true],
    ['a stalemated solo game', { kind: 'solo' }, { ...GAME_AFTER_E4, status: 'STALEMATE' }, true],
    ['a solo game that was left', { kind: 'solo' }, { ...GAME_AFTER_E4, status: 'LEFT' }, false],
    ['a player of a friend game', { kind: 'player', color: 'WHITE' }, { ...FULL, lastMove: 'e2e4' }, false],
    ['a watcher', { kind: 'watcher' }, { ...FULL, lastMove: 'e2e4' }, false],
  ])('decides for %s', (_case, viewer, game, allowed) => {
    expect(canUndo(viewer, game)).toBe(allowed)
  })
})

describe('drawOfferView', () => {
  const WHITE_PLAYER = { kind: 'player', color: 'WHITE' } as const
  const OFFERED_BY_BLACK: Game = { ...FULL, drawOfferedBy: 'BLACK' }

  it.each<[string, ReturnType<typeof viewerOf>, Game, ReturnType<typeof drawOfferView>]>([
    ['a player may offer when no offer is open', WHITE_PLAYER, FULL, { kind: 'noOffer', canOffer: true }],
    ['a player sees their own offer', WHITE_PLAYER, { ...FULL, drawOfferedBy: 'WHITE' }, { kind: 'yours' }],
    ['a player sees the offer to them', WHITE_PLAYER, OFFERED_BY_BLACK, { kind: 'toYou', by: 'BLACK' }],
    ['a watcher sees an offer', { kind: 'watcher' }, OFFERED_BY_BLACK, { kind: 'watching', by: 'BLACK' }],
    ['a watcher may not offer', { kind: 'watcher' }, FULL, { kind: 'noOffer', canOffer: false }],
    ['nothing in a solo game', { kind: 'solo' }, NEW_GAME, null],
    ['nothing while the game waits', WHITE_PLAYER, FRIEND_GAME_WAITING, null],
    ['nothing once the game has ended', WHITE_PLAYER, { ...FULL, status: 'DRAW_AGREED' }, null],
    ['nothing for someone who can still join', { kind: 'canJoin' }, { ...FRIEND_GAME_WAITING, yourColor: null }, null],
  ])('decides that %s', (_case, viewer, game, view) => {
    expect(drawOfferView(viewer, game)).toEqual(view)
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
    ["to someone watching another's solo game", { kind: 'watcher' }, OTHERS_SOLO_GAME],
    ['to the creator while the game waits', { kind: 'player', color: 'WHITE' }, FRIEND_GAME_WAITING],
    ['to someone who can still join', { kind: 'canJoin' }, WAITING_FOR_SOMEONE],
    ['once the game has ended', { kind: 'watcher' }, { ...FULL, status: 'LEFT' }],
  ])('shows nobody %s', (_case, viewer, game) => {
    expect(presenceShown(viewer, game)).toEqual([])
  })
})
