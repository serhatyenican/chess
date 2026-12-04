import type { CSSProperties } from 'react'

// The board's own look and the marks it puts on squares. React-chessboard takes them as style objects, not CSS
// classes. In their own module, so tests can find the marks on the page.

/** The light squares: cream (#270). */
export const LIGHT_SQUARE_STYLE: CSSProperties = { backgroundColor: '#f0e9d6' }

/** The dark squares: a calm sage green, close to the app's accent (#270). */
export const DARK_SQUARE_STYLE: CSSProperties = { backgroundColor: '#6f9a76' }

/** The board as a whole: slightly rounded and lifted off the page. Inline styles can use the CSS variables too. */
export const BOARD_STYLE: CSSProperties = {
  borderRadius: 'var(--radius)',
  overflow: 'hidden',
  boxShadow: '0 2px 8px rgb(0 0 0 / 0.25)',
}

/** The two squares of the move played last, from and to. Paler than the selected piece's yellow. */
export const LAST_MOVE_STYLE: CSSProperties = { background: 'rgba(255, 235, 59, 0.35)' }

/** The king of the side to move, when it is in check. */
export const CHECK_STYLE: CSSProperties = {
  background: 'radial-gradient(circle, rgba(220, 38, 38, 0.85) 25%, transparent 75%)',
}

/** The square of the selected piece. */
export const SELECTED_STYLE: CSSProperties = { background: 'rgba(250, 204, 21, 0.55)' }

/** A square the selected piece can move to. */
export const TARGET_STYLE: CSSProperties = {
  background: 'radial-gradient(circle, rgba(0, 0, 0, 0.25) 18%, transparent 22%)',
}
