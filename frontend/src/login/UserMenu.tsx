import { useState } from 'react'
import { ApiError } from '../api/ApiError'
import { logOut } from '../api/session'
import { useLogin } from './login'

/** "Logged in as serhat" and a "Log out" button, in the header. Nothing while nobody is logged in. */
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
    <div>
      Logged in as <strong>{user.username}</strong>{' '}
      <button type="button" onClick={handleLogOut}>
        Log out
      </button>
      {error && <p role="alert">{error}</p>}
    </div>
  )
}

export default UserMenu
