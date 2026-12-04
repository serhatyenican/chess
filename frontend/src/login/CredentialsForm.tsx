import { type FormEvent, type ReactNode, useState } from 'react'
import { ApiError } from '../api/ApiError'
import { type User, USERNAME_PATTERN } from '../api/user'

type Props = {
  /** The form's heading and its button's label, e.g. "Log in". */
  action: string
  /** Sends the username and password to the server. */
  submit: (username: string, password: string) => Promise<User>
  /** Called with the user once the server has logged them in. */
  onLoggedIn: (user: User) => void
  /** For sign-up: the password field's `autocomplete` is then "new-password", so password managers offer one. */
  newPassword?: boolean
  /** Shown below the fields, such as the rules for a new account. */
  hint?: ReactNode
  /** Shown below the form, such as a link to the other form. */
  children: ReactNode
}

/**
 * A username and password form, shared by the login and the sign-up page. While it is sent, the button is disabled;
 * if the server refuses, its reason (the ProblemDetail's detail) is shown, and the user can try again.
 */
function CredentialsForm({ action, submit, onLoggedIn, newPassword = false, hint, children }: Props) {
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
    <section>
      <h2>{action}</h2>
      <form onSubmit={handleSubmit}>
        <p>
          <label>
            Username{' '}
            <input
              name="username"
              autoComplete="username"
              required
              // The browser checks the rules for a new account before sending; a login accepts any name.
              {...(newPassword ? { pattern: USERNAME_PATTERN, maxLength: 20 } : {})}
              value={username}
              onChange={(e) => setUsername(e.target.value)}
            />
          </label>
        </p>
        <p>
          <label>
            Password{' '}
            <input
              name="password"
              type="password"
              autoComplete={newPassword ? 'new-password' : 'current-password'}
              required
              minLength={newPassword ? 8 : undefined}
              value={password}
              onChange={(e) => setPassword(e.target.value)}
            />
          </label>
        </p>
        {hint}
        <button type="submit" className="primary" disabled={sending}>
          {action}
        </button>
        {error && <p role="alert">{error}</p>}
      </form>
      {children}
    </section>
  )
}

export default CredentialsForm
