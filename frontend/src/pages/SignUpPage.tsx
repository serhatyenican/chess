import { Link, Navigate, useLocation } from 'react-router'
import { signUp } from '../api/session'
import CredentialsForm from '../login/CredentialsForm'
import { useLogin } from '../login/login'
import { returnPath } from '../login/returnTo'

/**
 * Creates an account, which logs it in, then returns to the page that sent the user to log in, or the start page.
 * The browser checks the rules (ADR 0019) before sending; the server checks them again.
 */
function SignUpPage() {
  const { user, loggedIn } = useLogin()
  const location = useLocation()

  if (user !== null) {
    return <Navigate to={returnPath(location)} replace />
  }
  return (
    <CredentialsForm
      action="Sign up"
      submit={signUp}
      onLoggedIn={loggedIn}
      newPassword
      hint={<p>Username: 3–20 letters, digits or _. Password: at least 8 characters.</p>}
    >
      <p>
        Already have an account?{' '}
        <Link to="/login" state={location.state} replace>
          Log in
        </Link>
      </p>
    </CredentialsForm>
  )
}

export default SignUpPage
