import type { Game } from '../api/game'

/** Where a game came from: an answer to one of this page's own requests, or a push to the game's subscribers. */
export type UpdateSource = 'rest' | 'push'

/**
 * Returns the game the page should show after another one arrives from the server (ADR 0016).
 *
 * - The game state (position, status, players) comes from whichever of the two has the higher `version`. A REST
 *   answer and a push can arrive in either order, so an older one that arrives late is ignored. The same change
 *   arrives twice with the same version, from the answer and from the push; the first one is kept.
 * - The page's own color (`yourColor`) is not part of that rule. Only a REST answer knows it, since a push is the same
 *   for every subscriber and always says null. So a push never changes it, and a REST answer sets it, even when its
 *   game state is older. Without that, the first push would leave a player's page without their color.
 * - A REST answer without a color doesn't undo a known one: nobody ever gives up a seat (ADR 0020), so such an answer
 *   can only be an older one, e.g. a catch-up started before the join.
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
