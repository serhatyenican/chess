import { type FormEvent, type ReactNode, useId, useState } from 'react'
import { ApiError } from '../api/ApiError'
import { type User, USERNAME_PATTERN } from '../api/user'
import styles from './CredentialsForm.module.css'

type Props = {
  /** The form's heading and its button's label, e.g. "Log in". */
  action: string
  /** Sends the username and password to the server. */
  submit: (username: string, password: string) => Promise<User>
  /** Called with the user once the server has logged them in. */
  onLoggedIn: (user: User) => void
  /** For sign-up: the password field's `autocomplete` is then "new-password", so password managers offer one. */
  newPassword?: boolean
  /** One line under the heading, such as "Welcome back". */
  lead: string
  /** Shown under the username field and read with it, such as the rules for a new username. */
  usernameHint?: string
  /** Shown under the password field and read with it, such as the rules for a new password. */
  passwordHint?: string
  /** Shown below the form, such as a link to the other form. */
  children: ReactNode
}

/**
 * A username and password form, shared by the login and the sign-up page. While it is sent, the button is disabled;
 * if the server refuses, its reason (the ProblemDetail's detail) is shown, and the user can try again.
 */
function CredentialsForm({
  action,
  submit,
  onLoggedIn,
  newPassword = false,
  lead,
  usernameHint,
  passwordHint,
  children,
}: Props) {
  // Unique ids, so each field can point to its hint (aria-describedby): screen readers read the hint with the field.
  const usernameHintId = useId()
  const passwordHintId = useId()
  const [username, setUsername] = useState('')
  const [password, setPassword] = useState('')
  const [sending, setSending] = useState(false)
  const [error, setError] = useState<string | null>(null)

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    // Without this, the browser would send the form itself and load a new page.
    event.preventDefault()
    setSending(true)
    setError(null)
    try {
      onLoggedIn(await submit(username, password))
    } catch (e) {
      if (e instanceof ApiError) {
        setError(e.detail)
      } else {
        console.error(e)
        setError('Something went wrong. Please try again.')
      }
      setSending(false)
    }
  }

  return (
    <div className={styles.page}>
      <section className={`card ${styles.card}`}>
        <h2>{action}</h2>
        <p className={styles.lead}>{lead}</p>
        <form onSubmit={handleSubmit} className={styles.form}>
          <div className={styles.fieldGroup}>
            <label className={styles.field}>
              Username
              <input
                name="username"
                autoComplete="username"
                required
                // The browser checks the rules for a new account before sending; a login accepts any name.
                {...(newPassword ? { pattern: USERNAME_PATTERN, maxLength: 20 } : {})}
                aria-describedby={usernameHint ? usernameHintId : undefined}
                value={username}
                onChange={(e) => setUsername(e.target.value)}
              />
            </label>
            {usernameHint && (
              <span id={usernameHintId} className={styles.hint}>
                {usernameHint}
              </span>
            )}
          </div>
          <div className={styles.fieldGroup}>
            <label className={styles.field}>
              Password
              <input
                name="password"
                type="password"
                autoComplete={newPassword ? 'new-password' : 'current-password'}
                required
                minLength={newPassword ? 8 : undefined}
                aria-describedby={passwordHint ? passwordHintId : undefined}
                value={password}
                onChange={(e) => setPassword(e.target.value)}
              />
            </label>
            {passwordHint && (
              <span id={passwordHintId} className={styles.hint}>
                {passwordHint}
              </span>
            )}
          </div>
          {/* The server's answer is about the whole form, so it stands above the button, not at a field. */}
          {error && (
            <p role="alert" className={styles.error}>
              {error}
            </p>
          )}
          <button type="submit" className={`primary ${styles.submit}`} disabled={sending}>
            {action}
          </button>
        </form>
      </section>
      <div className={styles.other}>{children}</div>
    </div>
  )
}

export default CredentialsForm
