import { useEffect, useEffectEvent, useState } from 'react'
import type { Color, Game, Presence } from './game'
import { getGame } from './games'
import { watchGame } from './liveGame'

/** Whether the page currently receives live updates. */
export type LiveConnection = 'connecting' | 'connected' | 'lost'

/** What useLiveGame needs from the page. */
type LiveGameOptions = {
  gameId: string
  /**
   * The color this page plays, or null. When it changes, after joining, the page connects again: the server decides
   * whether a connection holds a seat when it subscribes, so only a new subscription counts the new player as online
   * (ADR 0016, ADR 0020).
   */
  yourColor: Color | null
  onPush: (game: Game) => void
  onCatchUp: (game: Game) => void
}

/** What useLiveGame reports back. */
type LiveGame = {
  connection: LiveConnection
  /** Which players have the game open; undefined until the server has said, and while the connection is lost. */
  presence: Presence | undefined
}

/**
 * Keeps a game's page up to date while it is open (ADR 0016): connects to the game's topic when the component appears
 * and disconnects when it goes away. A hook is a function that lets a component start something like this, here with
 * `useEffect`, whose returned function is the cleanup.
 *
 * Every pushed game goes to `onPush`. STOMP doesn't replay what a browser missed while it was disconnected, so after
 * each (re)connect the game is loaded once with `GET` and goes to `onCatchUp`. The subscription is already active by
 * then, so no change can fall into the gap. The two callbacks are kept apart because a REST answer carries the
 * caller's own color, and a push doesn't.
 *
 * Returns the state of the connection, so the page can say when it is lost, and which players are online.
 */
export function useLiveGame({ gameId, yourColor, onPush, onCatchUp }: LiveGameOptions): LiveGame {
  const [connection, setConnection] = useState<LiveConnection>('connecting')
  const [presence, setPresence] = useState<Presence | undefined>(undefined)

  // The effect below runs once per game id and color. useEffectEvent lets it call the latest callbacks the page
  // passed, without connecting again whenever they change (they are new functions on every render).
  const push = useEffectEvent(onPush)
  const catchUp = useEffectEvent(onCatchUp)

  useEffect(() => {
    // Set by the cleanup, so nothing reaches the page after it has gone, such as the report of the closed connection.
    let closed = false
    const stop = watchGame(gameId, {
      onGame: (game) => {
        if (!closed) push(game)
      },
      onPresence: (update) => {
        if (!closed) setPresence(update)
      },
      onConnected: () => {
        if (closed) return
        setConnection('connected')
        getGame(gameId).then(
          (game) => {
            if (!closed) catchUp(game)
          },
          () => {
            // Nothing to show: if the server can't be reached, the connection drops too, and the next reconnect
            // catches up again.
          },
        )
      },
      onDisconnected: () => {
        if (closed) return
        setConnection('lost')
        // Nobody can tell who is online while the connection is lost; the server says again after the reconnect.
        setPresence(undefined)
      },
    })
    return () => {
      closed = true
      stop()
    }
  }, [gameId, yourColor])

  return { connection, presence }
}
