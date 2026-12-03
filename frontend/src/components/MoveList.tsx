import { type CSSProperties, useEffect, useId, useRef } from 'react'
import type { PlayedMove } from '../api/game'
import { movePairs } from '../chess/movePairs'

type MoveListProps = {
  /** The game's moves so far, in order, as the server sends them with every answer and push (#233). */
  moves: PlayedMove[]
  /** The ply whose position the board shows while looking back (0 is the starting position), or null while it follows the game. */
  viewedPly: number | null
  /** Shows the position after this ply, or follows the game again with null. */
  onView: (ply: number | null) => void
}

/** A move drawn as text, although it is a button: clicking it shows the board after it. */
const MOVE_BUTTON_STYLE: CSSProperties = {
  background: 'none',
  border: 'none',
  padding: '0 2px',
  font: 'inherit',
  color: 'inherit',
  cursor: 'pointer',
}

/**
 * The moves of the game so far, next to the board (#234), and the controls to look back at them (#235).
 *
 * One numbered line per pair of moves, "1. e4 e5", in chess notation; the `<ol>` numbers the lines itself. The move
 * whose position the board shows is marked with `aria-current`: the last one while the board follows the game. A click
 * on a move, the buttons under the list, or the ← and → keys show the board after another move; showing the last move
 * again, or "Back to the game", follows the game again. New moves don't change what is shown while looking back.
 */
function MoveList({ moves, viewedPly, onView }: MoveListProps) {
  const headingId = useId()
  // A ref is React's handle on the drawn element, here to scroll it: like a field that holds the DOM node.
  const listRef = useRef<HTMLOListElement>(null)
  const lastPly = moves.length
  const shownPly = viewedPly ?? lastPly

  /** Shows the position after this ply; the newest one means following the game again. */
  function show(ply: number) {
    onView(ply >= lastPly ? null : Math.max(ply, 0))
  }

  // Runs after React has drawn the list, whenever the number of moves changes. Only while following the game: while
  // looking back, the list stays where the user is looking.
  useEffect(() => {
    const list = listRef.current
    if (list && viewedPly === null) {
      list.scrollTop = list.scrollHeight
    }
  }, [moves.length, viewedPly])

  // The ← and → keys, on the whole page. The effect has no dependency list, so it runs after every render: the cleanup
  // removes the previous listener and a new one sees the current moves. Removing it when the page goes away is like
  // @PreDestroy. Keys are left alone while typing in a field, with a modifier held, or while a dialog is open, such as
  // "Resign this game?" or the promotion picker.
  useEffect(() => {
    function handleKey(event: KeyboardEvent) {
      if (event.altKey || event.ctrlKey || event.metaKey || event.shiftKey || ignoresKeys(event.target)) {
        return
      }
      if (event.key === 'ArrowLeft' && shownPly > 0) {
        event.preventDefault()
        show(shownPly - 1)
      } else if (event.key === 'ArrowRight' && shownPly < lastPly) {
        event.preventDefault()
        show(shownPly + 1)
      }
    }
    window.addEventListener('keydown', handleKey)
    return () => window.removeEventListener('keydown', handleKey)
  })

  if (moves.length === 0) {
    return (
      <section aria-labelledby={headingId} style={{ minWidth: 180 }}>
        <h2 id={headingId}>Moves</h2>
        <p>No moves yet</p>
      </section>
    )
  }

  return (
    <section aria-labelledby={headingId} style={{ minWidth: 180 }}>
      <h2 id={headingId}>Moves</h2>
      <ol ref={listRef} style={{ maxHeight: 440, overflowY: 'auto', margin: 0, paddingRight: 8 }}>
        {movePairs(moves).map(({ white, black }) => (
          <li key={white.ply}>
            <MoveButton move={white} shown={white.ply === shownPly} onClick={() => show(white.ply)} />
            {black && (
              <>
                {' '}
                <MoveButton move={black} shown={black.ply === shownPly} onClick={() => show(black.ply)} />
              </>
            )}
          </li>
        ))}
      </ol>
      <p style={{ display: 'flex', gap: 4 }}>
        <button type="button" aria-label="First move" onClick={() => show(0)} disabled={shownPly === 0}>
          ⏮
        </button>
        <button type="button" aria-label="Previous move" onClick={() => show(shownPly - 1)} disabled={shownPly === 0}>
          ◀
        </button>
        <button type="button" aria-label="Next move" onClick={() => show(shownPly + 1)} disabled={viewedPly === null}>
          ▶
        </button>
        <button type="button" aria-label="Last move" onClick={() => show(lastPly)} disabled={viewedPly === null}>
          ⏭
        </button>
      </p>
      {viewedPly !== null && (
        <p>
          <button type="button" onClick={() => onView(null)}>
            Back to the game
          </button>
        </p>
      )}
    </section>
  )
}

/** One move in SAN. The one the board shows is marked as the current step and drawn in bold. */
function MoveButton({ move, shown, onClick }: { move: PlayedMove; shown: boolean; onClick: () => void }) {
  return (
    <button
      type="button"
      onClick={onClick}
      aria-current={shown ? 'step' : undefined}
      style={{ ...MOVE_BUTTON_STYLE, fontWeight: shown ? 'bold' : 'normal' }}
    >
      {move.san}
    </button>
  )
}

/** Whether a key pressed here belongs to something else: a field being typed in, or an open dialog. */
function ignoresKeys(target: EventTarget | null): boolean {
  if (document.querySelector('dialog[open]')) {
    return true
  }
  return (
    target instanceof HTMLElement &&
    (target.isContentEditable || ['INPUT', 'TEXTAREA', 'SELECT'].includes(target.tagName))
  )
}

export default MoveList
