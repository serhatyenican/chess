import { useEffect, useId, useState } from 'react'
import { Link } from 'react-router'
import { ApiError } from '../api/ApiError'
import type { GameSummary } from '../api/game'
import { listGames } from '../api/games'
import { gameLine } from '../chess/gameLines'
import styles from './MyGames.module.css'

type State =
  | { kind: 'loading' }
  // `loadedAt` is when the list arrived: the lines show a game's year only if it isn't this one.
  | { kind: 'loaded'; games: GameSummary[]; loadedAt: Date }
  | { kind: 'failed'; message: string }

/**
 * The logged-in user's games (#208), from `GET /api/games`: ongoing first, then the one that changed last first, as the
 * server sorts them, under the headings "Ongoing" and "Finished" (#253). One line per game (#223), a link to its page.
 * Only the first page for now (20 games); the server also says whether more follow.
 */
function MyGames() {
  const [state, setState] = useState<State>({ kind: 'loading' })

  // Loaded once, after React has drawn the page. The cleanup ignores an answer that arrives after the list has gone,
  // as on the game page.
  useEffect(() => {
    let ignore = false
    listGames()
      .then((list) => {
        if (!ignore) setState({ kind: 'loaded', games: list.games, loadedAt: new Date() })
      })
      .catch((e: unknown) => {
        if (!ignore) setState({ kind: 'failed', message: failureMessage(e) })
      })
    return () => {
      ignore = true
    }
  }, [])

  return (
    <section className="card" aria-labelledby="my-games">
      <h2 id="my-games">My games</h2>
      <MyGamesContent state={state} />
    </section>
  )
}

function MyGamesContent({ state }: { state: State }) {
  switch (state.kind) {
    case 'loading':
      return <p className={styles.empty}>Loading your games…</p>
    case 'failed':
      return (
        <p role="alert" className={styles.error}>
          {state.message}
        </p>
      )
    case 'loaded': {
      if (state.games.length === 0) {
        return <p className={styles.empty}>No games yet. Start one above.</p>
      }
      // The server sends the ongoing games first, each group newest first; the page only shows where they split.
      const ongoing = state.games.filter((game) => game.status === 'IN_PROGRESS')
      const finished = state.games.filter((game) => game.status !== 'IN_PROGRESS')
      return (
        <>
          <GameGroup title="Ongoing" games={ongoing} loadedAt={state.loadedAt} />
          <GameGroup title="Finished" games={finished} loadedAt={state.loadedAt} />
        </>
      )
    }
  }
}

/** One group of games under its own heading, one line per game; nothing for a group without games. */
function GameGroup({ title, games, loadedAt }: { title: string; games: GameSummary[]; loadedAt: Date }) {
  const headingId = useId()
  if (games.length === 0) {
    return null
  }
  return (
    <section aria-labelledby={headingId}>
      <h3 id={headingId} className={styles.group}>
        {title}
      </h3>
      <ul className={styles.list}>
        {games.map((game) => {
          const line = gameLine(game, loadedAt)
          return (
            <li key={game.id} className={styles.row}>
              {/* A real link, so a game can also be opened in a new tab. The " · " between the parts keeps the text
                  of the whole line, which is how screen readers (and tests) name the link. */}
              <Link to={`/games/${game.id}`} className={styles.link}>
                <strong>{line.who}</strong> · <span className={styles.details}>{line.details}</span>
              </Link>
            </li>
          )
        })}
      </ul>
    </section>
  )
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
