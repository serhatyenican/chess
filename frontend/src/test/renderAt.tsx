import { render } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router'
import App from '../App'
import type { User } from '../api/user'
import LoginProvider from '../login/LoginProvider'

/** The user that tests are logged in as, unless they say otherwise. */
export const TEST_USER: User = { id: '7d3c3c51-0d7e-4b8a-9a43-5d3c1f0b9e21', username: 'serhat' }

type Options = {
  /**
   * Who is logged in: TEST_USER by default, null for nobody, or 'ask' to let the app ask the server
   * (`GET /api/session`, which the test file then mocks), as it does when it starts.
   */
  loggedIn?: User | null | 'ask'
}

/**
 * Renders the whole app as if the browser had opened this URL. A MemoryRouter keeps the URL in memory instead of
 * the address bar, so a test can start anywhere and see which page a navigation leads to.
 */
export function renderAt(url: string, { loggedIn = TEST_USER }: Options = {}) {
  return {
    user: userEvent.setup(),
    ...render(
      <MemoryRouter initialEntries={[url]}>
        <LoginProvider initialUser={loggedIn === 'ask' ? undefined : loggedIn}>
          <App />
        </LoginProvider>
      </MemoryRouter>,
    ),
  }
}
