import { useState } from 'react'
import { ApiError } from '../api/ApiError'
import { logOut } from '../api/session'
import { useLogin } from './login'
import styles from './UserMenu.module.css'

/** "Logged in as serhat" and a "Log out" button, in the top bar. Nothing while nobody is logged in. */
function UserMenu() {
  const { user, loggedOut } = useLogin()
  const [error, setError] = useState<string | null>(null)

  if (user === null) {
    return null
  }

  async function handleLogOut() {
    setError(null)
    try {
      await logOut()
      // RequireLogin then sends the user to the login page.
      loggedOut()
    } catch (e) {
      if (!(e instanceof ApiError)) console.error(e)
      setError(e instanceof ApiError ? e.detail : 'Something went wrong. Please try again.')
    }
  }

  return (
    <div className={styles.menu}>
      <span className={styles.user}>
        <span className={styles.prefix}>Logged in as </span>
        <strong>{user.username}</strong>
      </span>
      <button type="button" onClick={handleLogOut}>
        Log out
      </button>
      {error && (
        <p role="alert" className={styles.error}>
          {error}
        </p>
      )}
    </div>
  )
}

export default UserMenu
