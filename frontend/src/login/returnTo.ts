import type { Location } from 'react-router'

/**
 * Where to go after logging in or signing up, passed in the router's navigation state. The state is kept in the
 * browser's history entry, not in the URL, so no link can send someone elsewhere after their login (an "open
 * redirect"), and it survives a reload of the login page.
 */
export type ReturnTo = { from: string }

/** The page that sent the user to log in, or the start page. */
export function returnPath(location: Location): string {
  const state = location.state as Partial<ReturnTo> | null
  return typeof state?.from === 'string' ? state.from : '/'
}
