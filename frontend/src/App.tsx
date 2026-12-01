import { Route, Routes, useLocation } from 'react-router'
import ErrorBoundary from './components/ErrorBoundary'
import RequireLogin from './login/RequireLogin'
import UserMenu from './login/UserMenu'
import GamePage from './pages/GamePage'
import LoginPage from './pages/LoginPage'
import NotFoundPage from './pages/NotFoundPage'
import SignUpPage from './pages/SignUpPage'
import StartPage from './pages/StartPage'

// The layout and the routes. The router (BrowserRouter) and who is logged in (LoginProvider) are set up in main.tsx,
// so tests can render the app in a MemoryRouter at any URL, with any user, instead.
function App() {
  const location = useLocation()

  return (
    <>
      <header>
        <h1>Chess</h1>
        <UserMenu />
      </header>
      <main>
        {/* A render error shows an error page here, below the header. Keyed by the path, so a navigation (the
            error page's link, or the browser's back button) starts with a fresh boundary instead of the error. */}
        <ErrorBoundary key={location.pathname}>
          <Routes>
            <Route path="/login" element={<LoginPage />} />
            <Route path="/signup" element={<SignUpPage />} />
            {/* Everything else needs login (ADR 0019), the "Page not found" page too. */}
            <Route element={<RequireLogin />}>
              <Route path="/" element={<StartPage />} />
              <Route path="/games/:id" element={<GamePage />} />
              <Route path="*" element={<NotFoundPage />} />
            </Route>
          </Routes>
        </ErrorBoundary>
      </main>
    </>
  )
}

export default App
