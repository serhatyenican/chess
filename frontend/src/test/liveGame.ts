import { act } from '@testing-library/react'
import type { Game, Presence } from '../api/game'
import type { LiveGameListener } from '../api/liveGame'

// A stand-in for src/api/liveGame.ts in every test, set up in setup.ts, so no test opens a real WebSocket.
// It has the same exports, and tests drive it through `liveGame` below: connect, push a game, drop the connection.
// Until a test connects, the page simply has no live connection yet, as in the first moments after it opens.

let watching: { gameId: string; listener: LiveGameListener } | undefined

let opened = 0

export function watchGame(gameId: string, listener: LiveGameListener): () => void {
  const connection = { gameId, listener }
  watching = connection
  opened++
  return () => {
    if (watching === connection) watching = undefined
  }
}

export function liveGameUrl(): string {
  return 'ws://localhost/api/ws'
}

function listener(): LiveGameListener {
  if (!watching) throw new Error('No page is watching a game')
  return watching.listener
}

/** Drives the live connection of the page under test. Each call is wrapped in act(), since it updates React state. */
export const liveGame = {
  /** The id of the game the page watches, or undefined if none does (any more). */
  watchedGameId(): string | undefined {
    return watching?.gameId
  },

  /** How many connections the page has opened so far, the first one included. */
  connectionsOpened(): number {
    return opened
  },

  /** The connection is up: the page catches up by loading the game. */
  connect() {
    act(() => listener().onConnected())
  },

  /** The server pushes a game to everyone watching it. */
  push(game: Game) {
    act(() => listener().onGame(game))
  },

  /** The server pushes which players have the game open. */
  pushPresence(presence: Presence) {
    act(() => listener().onPresence(presence))
  },

  /** The connection is lost. */
  drop() {
    act(() => listener().onDisconnected())
  },

  reset() {
    watching = undefined
    opened = 0
  },
}
