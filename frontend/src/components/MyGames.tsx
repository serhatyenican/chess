import { useEffect, useState } from 'react'
import { Link } from 'react-router'
import { ApiError } from '../api/ApiError'
import type { GameSummary } from '../api/game'
import { listGames } from '../api/games'

type State =
  | { kind: 'loading' }
  | { kind: 'loaded'; games: GameSummary[] }
  | { kind: 'failed'; message: string }

/**
 * The logged-in user's games (#208), from `GET /api/games`: ongoing first, then the one that changed last first, as the
 * server sorts them. One line per game, a link to its page. Only the first page for now (20 games); the server also
 * says whether more follow.
 */
function MyGames() {
  const [state, setState] = useState<State>({ kind: 'loading' })

  // Loaded once, after React has drawn the page. The cleanup ignores an answer that arrives after the list has gone,
  // as on the game page.
  useEffect(() => {
    let ignore = false
    listGames()
      .then((list) => {
        if (!ignore) setState({ kind: 'loaded', games: list.games })
      })
      .catch((e: unknown) => {
        if (!ignore) setState({ kind: 'failed', message: failureMessage(e) })
      })
    return () => {
      ignore = true
    }
  }, [])

  return (
    <section aria-labelledby="my-games">
      <h2 id="my-games">My games</h2>
      <MyGamesContent state={state} />
    </section>
  )
}

function MyGamesContent({ state }: { state: State }) {
  switch (state.kind) {
    case 'loading':
      return <p>Loading your games…</p>
    case 'failed':
      return <p role="alert">{state.message}</p>
    case 'loaded':
      if (state.games.length === 0) {
        return <p>No games yet</p>
      }
      return (
        <ul>
          {state.games.map((game) => (
            <li key={game.id}>
              {/* A real link, so a game can also be opened in a new tab. */}
              <Link to={`/games/${game.id}`}>
                {opponentLabel(game)} · {game.status === 'IN_PROGRESS' ? 'In progress' : 'Ended'}
              </Link>
            </li>
          ))}
        </ul>
      )
  }
}

/** Who the game is against: "Solo", "vs alice", or a friend game that still waits for its second player. */
function opponentLabel(game: GameSummary): string {
  if (game.mode === 'SOLO') {
    return 'Solo'
  }
  return game.opponent === null ? 'Waiting for a friend' : `vs ${game.opponent}`
}

function failureMessage(e: unknown): string {
  if (e instanceof ApiError) {
    return e.detail
  }
  // Not an API error, so a bug in our own code: keep the stack trace in the browser console.
  console.error(e)
  return 'Could not load your games.'
}

export default MyGames
