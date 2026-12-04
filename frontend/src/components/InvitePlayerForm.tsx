import { type FormEvent, useEffect, useState } from 'react'
import { useNavigate } from 'react-router'
import { ApiError } from '../api/ApiError'
import type { Opponent } from '../api/game'
import { listOpponents, startGame } from '../api/games'
import { USERNAME_PATTERN } from '../api/user'
import { TIME_CONTROLS, timeControlLabel } from '../chess/timeControls'
import styles from './InvitePlayerForm.module.css'

/** The value of the "No limit" option; the others are their index in TIME_CONTROLS. */
const NO_LIMIT = ''

/**
 * Starts a friend game for one opponent (#227, ADR 0021) and opens its page, where it waits for them to join. The
 * opponent is typed in, or picked from the people the user played before, which fills in the field. The time control
 * is picked next to it (ADR 0018).
 * <p>
 * A form, so Enter in the field starts the game too, and the browser checks the field before anything is sent.
 */
function InvitePlayerForm() {
  const navigate = useNavigate()
  // The field is controlled: React keeps its value here, so a recent opponent's button can fill it in. Its pattern
  // refuses anything that can't be a username before it is sent, so the server's refusals left to show are an unknown
  // user and yourself (ADR 0021).
  const [opponent, setOpponent] = useState('')
  // The select's value: an <option> carries only a string, so it is NO_LIMIT or an index into TIME_CONTROLS.
  const [selected, setSelected] = useState(NO_LIMIT)
  const [recent, setRecent] = useState<Opponent[]>([])
  const [starting, setStarting] = useState(false)
  const [error, setError] = useState<string | null>(null)

  // Loaded once, after React has drawn the form. They are only a shortcut: if loading fails, the buttons stay away
  // and the field still works. The cleanup ignores an answer that arrives after the form has gone.
  useEffect(() => {
    let ignore = false
    listOpponents()
      .then((opponents) => {
        if (!ignore) setRecent(opponents)
      })
      .catch(() => {})
    return () => {
      ignore = true
    }
  }, [])

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    // Without this the browser would send the form itself and load a new page.
    event.preventDefault()
    setStarting(true)
    setError(null)
    try {
      const timeControl = selected === NO_LIMIT ? undefined : TIME_CONTROLS[Number(selected)]
      const game = await startGame({ mode: 'FRIEND', timeControl, opponent })
      // No setStarting(false) here: the new game's page replaces this one.
      navigate(`/games/${game.id}`)
    } catch (e) {
      if (e instanceof ApiError) {
        setError(e.detail)
      } else {
        // Not an API error, so a bug in our own code: keep the stack trace in the browser console.
        console.error(e)
        setError('Something went wrong. Please try again.')
      }
      setStarting(false)
    }
  }

  return (
    <form onSubmit={handleSubmit} aria-label="Invite a player" className={styles.form}>
      <label className={styles.field}>
        Username
        <input
          value={opponent}
          onChange={(e) => setOpponent(e.target.value)}
          required
          pattern={USERNAME_PATTERN}
          title="3–20 letters, digits or _"
          autoComplete="off"
        />
      </label>
      <label className={styles.field}>
        Time control
        <select value={selected} onChange={(e) => setSelected(e.target.value)}>
          <option value={NO_LIMIT}>No limit</option>
          {TIME_CONTROLS.map((tc, index) => (
            <option key={index} value={index}>
              {timeControlLabel(tc)}
            </option>
          ))}
        </select>
      </label>
      <button type="submit" className={`primary ${styles.submit}`} disabled={starting}>
        Invite a player
      </button>
      {recent.length > 0 && (
        <p className={styles.recent}>
          <span className={styles.recentLabel}>Recent opponents</span>
          {recent.map((recentOpponent) => (
            // type="button", so a click fills in the field instead of sending the form.
            <button
              key={recentOpponent.username}
              type="button"
              className={styles.pill}
              onClick={() => setOpponent(recentOpponent.username)}
            >
              {recentOpponent.username}
            </button>
          ))}
        </p>
      )}
      {error && (
        <p role="alert" className={styles.error}>
          {error}
        </p>
      )}
    </form>
  )
}

export default InvitePlayerForm
