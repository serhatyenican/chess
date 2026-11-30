import type { Game } from '../api/game'

/** Where a game came from: an answer to one of this page's own requests, or a push to everyone watching. */
export type UpdateSource = 'rest' | 'push'

/**
 * Returns the game the page should show after another one arrives from the server (ADR 0016).
 *
 * - The game state (position, status, players) comes from whichever of the two has the higher `version`. A REST
 *   answer and a push can arrive in either order, so an older one that arrives late is ignored. The same change
 *   arrives twice with the same version, from the answer and from the push; the first one is kept.
 * - The page's own color is not part of that rule. Only a REST answer knows it, since a push goes to everyone and
 *   always says null. So a push never changes it, and a REST answer sets it, even when its game state is older.
 *   Without that, a joiner whose join was pushed before their own answer arrived would stay a watcher.
 * - A REST answer without a color doesn't clear a known one: the page keeps its token while it is open, so the color
 *   can't go away, and such an answer can only be an older one, e.g. a catch-up started before the join.
 *
 * Returns `shown` itself when nothing changed, so React has nothing to draw again.
 */
export function applyUpdate(shown: Game, update: Game, source: UpdateSource): Game {
  const state = update.version > shown.version ? update : shown
  const yourColor = source === 'rest' ? (update.yourColor ?? shown.yourColor) : shown.yourColor
  if (state === shown && yourColor === shown.yourColor) {
    return shown
  }
  return { ...state, yourColor }
}
