import { useEffect, useEffectEvent, useState } from 'react'
import type { Game } from './game'
import { getGame } from './games'
import { watchGame } from './liveGame'

/** Whether the page currently receives live updates. */
export type LiveConnection = 'connecting' | 'connected' | 'lost'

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
 * Returns the state of the connection, so the page can say when it is lost.
 */
export function useLiveGame(
  gameId: string,
  onPush: (game: Game) => void,
  onCatchUp: (game: Game) => void,
): LiveConnection {
  const [connection, setConnection] = useState<LiveConnection>('connecting')

  // The effect below runs once per game id. useEffectEvent lets it call the latest callbacks the page passed, without
  // connecting again whenever they change (they are new functions on every render).
  const push = useEffectEvent(onPush)
  const catchUp = useEffectEvent(onCatchUp)

  useEffect(() => {
    // Set by the cleanup, so nothing reaches the page after it has gone, such as the report of the closed connection.
    let closed = false
    const stop = watchGame(gameId, {
      onGame: (game) => {
        if (!closed) push(game)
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
        if (!closed) setConnection('lost')
      },
    })
    return () => {
      closed = true
      stop()
    }
  }, [gameId])

  return connection
}
