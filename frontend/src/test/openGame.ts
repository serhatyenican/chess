import { waitFor } from '@testing-library/react'
import { expect, vi } from 'vitest'
import type { Game } from '../api/game'
import { getGame } from '../api/games'
import { topLeftSquare } from './board'
import { liveGame } from './liveGame'
import { renderAt } from './renderAt'

/**
 * Opens a game's page and waits until the board is drawn and the page watches the game live, so a test can push to it
 * right away. The board alone isn't enough: React runs the effect that starts watching after the render that draws
 * the board, so a push in between would find no page watching (issue #170).
 *
 * `getGame` answers with this game, so the test file must mock the API client with `vi.mock('../api/games')`.
 */
export async function openGame(game: Game) {
  vi.mocked(getGame).mockResolvedValue(game)
  const rendered = renderAt(`/games/${game.id}`)
  await waitFor(() => {
    expect(topLeftSquare()).not.toBeNull()
    expect(liveGame.watchedGameId()).toBe(game.id)
  })
  return rendered
}
