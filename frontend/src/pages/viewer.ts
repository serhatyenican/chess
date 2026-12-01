import type { Color, Game } from '../api/game'
import { opponent } from '../chess/colors'

/**
 * Who is looking at a game, which decides what the game page offers them (ADR 0020). One case per situation, so the
 * page can't mix them up, e.g. show a Join button to a player.
 *
 * It comes from the game alone: the server answers every request with `youPlay` and `yourColor` for the logged-in
 * user.
 */
export type Viewer =
  /** The owner of a solo game, who moves both sides. */
  | { kind: 'solo' }
  /** One of the two players of a friend game. */
  | { kind: 'player'; color: Color }
  /** Someone who isn't a player of a friend game that still waits for its second player. */
  | { kind: 'canJoin' }
  /** Anyone else, who can only watch: someone else's solo game, or a friend game that is full or has ended. */
  | { kind: 'watcher' }

export function viewerOf(game: Game): Viewer {
  if (game.mode === 'SOLO') {
    return game.youPlay ? { kind: 'solo' } : { kind: 'watcher' }
  }
  if (game.yourColor) {
    return { kind: 'player', color: game.yourColor }
  }
  if (game.status === 'IN_PROGRESS' && game.waitingForOpponent) {
    return { kind: 'canJoin' }
  }
  return { kind: 'watcher' }
}

/** The side at the bottom of the board: a player's own, White for everyone else. */
export function boardSide(viewer: Viewer): Color {
  return viewer.kind === 'player' ? viewer.color : 'WHITE'
}

/** Whether the viewer may move now: a solo game's owner always, a friend game's player only on their own turn. */
export function canMoveNow(viewer: Viewer, game: Game): boolean {
  switch (viewer.kind) {
    case 'solo':
      return true
    case 'player':
      return viewer.color === game.sideToMove
    case 'canJoin':
    case 'watcher':
      return false
  }
}

/** The two ways to end a game early (ADR 0017): leaving it without a winner, or resigning so the opponent wins. */
export type EndAction = 'leave' | 'resign'

/**
 * The button the viewer gets to end the game early, or null for none. One function decides, so the page can't show
 * both buttons, or one the server would refuse.
 *
 * A game in progress can be left where nobody could win: a solo game, or a friend game whose second player hasn't
 * joined yet. Once both players are there, a player can only resign. Watchers and joiners can do neither.
 */
export function endAction(viewer: Viewer, game: Game): EndAction | null {
  if (game.status !== 'IN_PROGRESS') {
    return null
  }
  switch (viewer.kind) {
    case 'solo':
      return 'leave'
    case 'player':
      return game.waitingForOpponent ? 'leave' : 'resign'
    case 'canJoin':
    case 'watcher':
      return null
  }
}

/**
 * Whether the viewer can take back the last move (#176): only the owner of a solo game with a move to take back, while
 * it goes on or after it ended in checkmate or stalemate, which then goes on again. A game that was left stays left.
 */
export function canUndo(viewer: Viewer, game: Game): boolean {
  return viewer.kind === 'solo' && game.lastMove !== null && game.status !== 'LEFT'
}

/**
 * What the viewer sees of draw offers in a running friend game with both players (ADR 0017), or null where there are
 * none: in a solo game, while the game waits for its second player, once it has ended, and for someone who can join.
 * One case per situation, so the page can't offer a draw on top of an open one, or show a watcher buttons.
 */
export type DrawOfferView =
  /** No open offer: a player may make one, a watcher just sees nothing. */
  | { kind: 'noOffer'; canOffer: boolean }
  /** The player's own offer, waiting for the opponent; they may withdraw it. */
  | { kind: 'yours' }
  /** The opponent's offer to this player, who may accept or decline it, or simply move. */
  | { kind: 'toYou'; by: Color }
  /** Someone's offer, as a watcher sees it. */
  | { kind: 'watching'; by: Color }

export function drawOfferView(viewer: Viewer, game: Game): DrawOfferView | null {
  if (game.mode !== 'FRIEND' || game.status !== 'IN_PROGRESS' || game.waitingForOpponent) {
    return null
  }
  const by = game.drawOfferedBy
  switch (viewer.kind) {
    case 'player':
      if (!by) return { kind: 'noOffer', canOffer: true }
      return by === viewer.color ? { kind: 'yours' } : { kind: 'toYou', by }
    case 'watcher':
      return by ? { kind: 'watching', by } : { kind: 'noOffer', canOffer: false }
    case 'solo':
    case 'canJoin':
      return null
  }
}

/**
 * The players whose online state the viewer sees (ADR 0016): a player sees their opponent's, a watcher both. Only
 * while a friend game is being played: a solo game has no opponent to wait for, a game that waits for its second
 * player has none yet, and once a game has ended there is nobody to wait for.
 */
export function presenceShown(viewer: Viewer, game: Game): Color[] {
  if (game.mode !== 'FRIEND' || game.status !== 'IN_PROGRESS' || game.waitingForOpponent) {
    return []
  }
  switch (viewer.kind) {
    case 'player':
      return [opponent(viewer.color)]
    case 'watcher':
      return ['WHITE', 'BLACK']
    case 'solo':
    case 'canJoin':
      return []
  }
}
