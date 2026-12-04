import { useEffect, useState } from 'react'
import { useNavigate } from 'react-router'
import { ApiError } from '../api/ApiError'
import type { Invite } from '../api/game'
import { declineGame, joinGame, listInvites } from '../api/games'
import { inviteLine, lineText } from '../chess/gameLines'
import styles from './InvitesList.module.css'

type State =
  | { kind: 'loading' }
  // `loadedAt` is when the list arrived: a line shows an invite's year only if it isn't this one.
  | { kind: 'loaded'; invites: Invite[]; loadedAt: Date }
  | { kind: 'failed'; message: string }

/**
 * The friend games that wait for the logged-in user to join them (#228, ADR 0021), from `GET /api/invites`: who
 * invited them, the time control and the day. "Join" joins the game and opens it, "Decline" declines it and takes it
 * off the list. The list is loaded with the start page, with no push; without invites it isn't shown at all.
 */
function InvitesList() {
  const navigate = useNavigate()
  const [state, setState] = useState<State>({ kind: 'loading' })
  // The id of the invite whose button was clicked, so neither of its buttons can be clicked again meanwhile.
  const [busy, setBusy] = useState<string | null>(null)
  const [error, setError] = useState<string | null>(null)

  // Loaded once, after React has drawn the page. The cleanup ignores an answer that arrives after the list has gone.
  useEffect(() => {
    let ignore = false
    listInvites()
      .then((invites) => {
        if (!ignore) setState({ kind: 'loaded', invites, loadedAt: new Date() })
      })
      .catch((e: unknown) => {
        if (!ignore) setState({ kind: 'failed', message: failureMessage(e, 'Could not load your invites.') })
      })
    return () => {
      ignore = true
    }
  }, [])

  async function handleJoin(invite: Invite) {
    setBusy(invite.gameId)
    setError(null)
    try {
      await joinGame(invite.gameId)
      // No setBusy(null) here: the game's page replaces the start page.
      navigate(`/games/${invite.gameId}`)
    } catch (e) {
      setError(failureMessage(e, 'Something went wrong. Please try again.'))
      setBusy(null)
    }
  }

  async function handleDecline(invite: Invite) {
    setBusy(invite.gameId)
    setError(null)
    try {
      await declineGame(invite.gameId)
      // The function form of setState gets the list as it is now.
      setState((shown) =>
        shown.kind === 'loaded'
          ? { ...shown, invites: shown.invites.filter((other) => other.gameId !== invite.gameId) }
          : shown,
      )
    } catch (e) {
      setError(failureMessage(e, 'Something went wrong. Please try again.'))
    }
    setBusy(null)
  }

  if (state.kind === 'loading' || (state.kind === 'loaded' && state.invites.length === 0)) {
    return null
  }
  return (
    <section className="card" aria-labelledby="invites">
      <h2 id="invites">Invites</h2>
      {state.kind === 'failed' ? (
        <p role="alert" className={styles.error}>
          {state.message}
        </p>
      ) : (
        <ul className={styles.list}>
          {state.invites.map((invite) => {
            const line = inviteLine(invite, state.loadedAt)
            const text = lineText(line)
            return (
              <li key={invite.gameId} className={styles.row}>
                <span>
                  <strong>{line.who}</strong> · <span className={styles.details}>{line.details}</span>
                </span>
                <span className={styles.buttons}>
                  <button
                    type="button"
                    className="primary"
                    aria-label={`Join: ${text}`}
                    onClick={() => handleJoin(invite)}
                    disabled={busy === invite.gameId}
                  >
                    Join
                  </button>
                  <button
                    type="button"
                    aria-label={`Decline: ${text}`}
                    onClick={() => handleDecline(invite)}
                    disabled={busy === invite.gameId}
                  >
                    Decline
                  </button>
                </span>
              </li>
            )
          })}
        </ul>
      )}
      {error && (
        <p role="alert" className={styles.error}>
          {error}
        </p>
      )}
    </section>
  )
}

/** The text to show for an error: the server's own text for an API error, this general one for anything else. */
function failureMessage(e: unknown, general: string): string {
  if (e instanceof ApiError) {
    return e.detail
  }
  // Not an API error, so a bug in our own code: keep the stack trace in the browser console.
  console.error(e)
  return general
}

export default InvitesList
