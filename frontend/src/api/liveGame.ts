import { Client } from '@stomp/stompjs'
import type { Game, Presence } from './game'

// Live updates of a game over STOMP (ADR 0016). A WebSocket is a connection that stays open, so the server can send
// to the browser at any time instead of only answering requests. STOMP adds topics on top: the browser subscribes to
// `/topic/games/{id}` and receives the game every time it changes. @stomp/stompjs is the standard browser library for
// it; in Java terms, it plays the part that Spring's WebSocketStompClient plays in our backend tests.
//
// This module only knows STOMP. Catching up after a (re)connect and deciding which game to show is the job of
// useLiveGame and the game page.

/** What a connection to a game reports. */
export interface LiveGameListener {
  /** The game, pushed after each change: as anyone sees it, with `yourColor` always null and `youPlay` false. */
  onGame(game: Game): void
  /** Which players have the game open, pushed whenever that changes and right after subscribing. */
  onPresence(presence: Presence): void
  /** The connection is up and subscribed, the first time and after each reconnect. */
  onConnected(): void
  /** The connection was lost. The client tries again by itself every few seconds. */
  onDisconnected(): void
}

/** How long to wait before trying again after the connection was lost. */
const RECONNECT_DELAY_MS = 5000

/** How often to send a heartbeat and to expect one from the server, as the server does (ADR 0016). */
const HEARTBEAT_MS = 10_000

/**
 * Connects to the game's topic and reports to the listener until the returned function is called, which closes the
 * connection for good.
 */
export function watchGame(gameId: string, listener: LiveGameListener): () => void {
  const client = new Client({
    brokerURL: liveGameUrl(window.location),
    reconnectDelay: RECONNECT_DELAY_MS,
    heartbeatIncoming: HEARTBEAT_MS,
    heartbeatOutgoing: HEARTBEAT_MS,
    onConnect: () => {
      client.subscribe(`/topic/games/${encodeURIComponent(gameId)}`, (message) => {
        // Trusted, not validated, like the REST answers: the backend is ours.
        listener.onGame(JSON.parse(message.body) as Game)
      })
      // After the game's topic: subscribing to it is what makes a player online (the server knows who from the login
      // that the handshake carried, ADR 0020), and the server pushes the presence to a new presence subscriber, so
      // this order gets the current state, this player included, right away.
      client.subscribe(`/topic/games/${encodeURIComponent(gameId)}/presence`, (message) => {
        listener.onPresence(JSON.parse(message.body) as Presence)
      })
      listener.onConnected()
    },
    onWebSocketClose: () => listener.onDisconnected(),
  })
  client.activate()
  return () => {
    void client.deactivate()
  }
}

/**
 * The address of the server's STOMP endpoint, on the same host as the page: `wss` for a page loaded over https (as
 * on AWS behind CloudFront), `ws` otherwise (as with `npm run dev`, where Vite passes it on to Spring).
 */
export function liveGameUrl(location: Pick<Location, 'protocol' | 'host'>): string {
  const scheme = location.protocol === 'https:' ? 'wss' : 'ws'
  return `${scheme}://${location.host}/api/ws`
}
