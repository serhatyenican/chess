import type { Color, Game } from '../api/game'
import { opponent } from '../chess/colors'

/**
 * Who is looking at a game, which decides what the game page offers them (ADR 0020). One case per situation, so the
 * page can't mix them up, e.g. show a Join button to a player.
 *
 * Only a game's players may see it (ADR 0023): there are no watchers, and the invited user joins from the start page
 * before opening the game. It comes from the game alone: the server answers every request with `youPlay` and
 * `yourColor` for the logged-in user.
 */
export type Viewer =
  /** The owner of a solo game, who moves both sides. */
  | { kind: 'solo' }
  /** One of the two players of a friend game. */
  | { kind: 'player'; color: Color }

export function viewerOf(game: Game): Viewer {
  if (game.mode === 'SOLO') {
    // The server shows a solo game only to its owner, so anything else is our own mistake.
    if (!game.youPlay) throw new Error('A solo game seen by someone who does not own it')
    return { kind: 'solo' }
  }
  // The server shows a friend game only to its players, who each have a color.
  if (!game.yourColor) throw new Error('A friend game seen by someone who does not play it')
  return { kind: 'player', color: game.yourColor }
}

/** The side at the bottom of the board: a player's own, White in a solo game. */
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
  }
}

/**
 * The ways to end a game early (ADR 0017): leaving a solo game, cancelling an invite (the creator leaves the friend
 * game before anyone joined, ADR 0021), or resigning so the opponent wins. Leaving and cancelling send the same
 * request; they differ in what the page says.
 */
export type EndAction = 'leave' | 'cancel' | 'resign'

/**
 * The button the viewer gets to end the game early, or null for none. One function decides, so the page can't show
 * both buttons, or one the server would refuse.
 *
 * A game in progress can be left where nobody could win: a solo game, or a friend game whose invited user hasn't
 * joined yet, which cancels the invite. Once both players are there, a player can only resign.
 */
export function endAction(viewer: Viewer, game: Game): EndAction | null {
  if (game.status !== 'IN_PROGRESS') {
    return null
  }
  switch (viewer.kind) {
    case 'solo':
      return 'leave'
    case 'player':
      return game.waitingForOpponent ? 'cancel' : 'resign'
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
 * What a player sees of draw offers in a running friend game with both players (ADR 0017), or null where there are
 * none: in a solo game, while the game waits for its second player, and once it has ended. One
 * case per situation, so the page can't offer a draw on top of an open one.
 */
export type DrawOfferView =
  /** No open offer: the player may make one. */
  | { kind: 'noOffer' }
  /** The player's own offer, waiting for the opponent; they may withdraw it. */
  | { kind: 'yours' }
  /** The opponent's offer to this player, who may accept or decline it, or simply move. */
  | { kind: 'toYou'; by: Color }

export function drawOfferView(viewer: Viewer, game: Game): DrawOfferView | null {
  if (game.mode !== 'FRIEND' || game.status !== 'IN_PROGRESS' || game.waitingForOpponent) {
    return null
  }
  const by = game.drawOfferedBy
  switch (viewer.kind) {
    case 'player':
      if (!by) return { kind: 'noOffer' }
      return by === viewer.color ? { kind: 'yours' } : { kind: 'toYou', by }
    case 'solo':
      return null
  }
}

/**
 * The players whose online state the viewer sees (ADR 0016): a player sees their opponent's. Only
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
    case 'solo':
      return []
  }
}
