import { Navigate, Outlet, useLocation } from 'react-router'
import { useLogin } from './login'
import { type ReturnTo } from './returnTo'

/**
 * Shows its child routes only to a logged-in user (ADR 0019). Anyone else goes to the login page, which remembers the
 * page they wanted, for example a game's link, and returns there after logging in; except after logging out, when the
 * next login starts at the start page. In Spring terms, the frontend's `.anyRequest().authenticated()`; the server
 * still checks every request itself.
 */
function RequireLogin() {
  const { user, loggedOutByUser } = useLogin()
  const location = useLocation()

  if (user === null && loggedOutByUser) {
    return <Navigate to="/login" replace />
  }
  if (user === null) {
    const returnTo: ReturnTo = { from: location.pathname + location.search + location.hash }
    return <Navigate to="/login" state={returnTo} replace />
  }
  return <Outlet />
}

export default RequireLogin
