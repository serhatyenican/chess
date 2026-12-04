import { Link, Navigate, useLocation } from 'react-router'
import { logIn } from '../api/session'
import CredentialsForm from '../login/CredentialsForm'
import { useLogin } from '../login/login'
import { returnPath } from '../login/returnTo'

/**
 * Logs in, then returns to the page that sent the user here (RequireLogin), or the start page. A logged-in user who
 * opens it goes there at once. The link to sign up passes the same page on.
 */
function LoginPage() {
  const { user, loggedIn } = useLogin()
  const location = useLocation()

  // Also how a successful login leaves the page: loggedIn() sets the user, and this render navigates.
  if (user !== null) {
    return <Navigate to={returnPath(location)} replace />
  }
  return (
    <CredentialsForm action="Log in" lead="Welcome back." submit={logIn} onLoggedIn={loggedIn}>
      <p>
        No account yet?{' '}
        <Link to="/signup" state={location.state} replace>
          Sign up
        </Link>
      </p>
    </CredentialsForm>
  )
}

export default LoginPage
