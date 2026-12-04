import { Link } from 'react-router'
import UserMenu from '../login/UserMenu'
import styles from './TopBar.module.css'

/**
 * The bar at the top of every page: the app's name, which leads to the start page, and who is logged in with "Log
 * out". On the login and sign-up pages nobody is logged in, so the right side stays empty.
 */
function TopBar() {
  return (
    <header className={styles.bar}>
      {/* The page's top heading: each page's own title is an h2 below it. */}
      <h1 className={styles.title}>
        <Link to="/" className={styles.name}>
          Chess
        </Link>
      </h1>
      <UserMenu />
    </header>
  )
}

export default TopBar
