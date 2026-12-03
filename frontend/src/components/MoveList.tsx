import { useEffect, useId, useRef } from 'react'
import type { PlayedMove } from '../api/game'
import { movePairs } from '../chess/movePairs'

type MoveListProps = {
  /** The game's moves so far, in order, as the server sends them with every answer and push (#233). */
  moves: PlayedMove[]
}

/**
 * The moves of the game so far, next to the board (#234): one numbered line per pair of moves, "1. e4 e5", in chess
 * notation. The `<ol>` numbers the lines itself. The last move is marked with `aria-current`, and the list scrolls to
 * it whenever a move is added or taken back.
 */
function MoveList({ moves }: MoveListProps) {
  const headingId = useId()
  // A ref is React's handle on the drawn element, here to scroll it: like a field that holds the DOM node.
  const listRef = useRef<HTMLOListElement>(null)
  const lastPly = moves.at(-1)?.ply

  // Runs after React has drawn the list, whenever the number of moves changes.
  useEffect(() => {
    const list = listRef.current
    if (list) {
      list.scrollTop = list.scrollHeight
    }
  }, [moves.length])

  return (
    <section aria-labelledby={headingId} style={{ minWidth: 180 }}>
      <h2 id={headingId}>Moves</h2>
      {moves.length === 0 ? (
        <p>No moves yet</p>
      ) : (
        <ol ref={listRef} style={{ maxHeight: 480, overflowY: 'auto', margin: 0, paddingRight: 8 }}>
          {movePairs(moves).map(({ white, black }) => (
            <li key={white.ply}>
              <MoveText move={white} last={white.ply === lastPly} />
              {black && (
                <>
                  {' '}
                  <MoveText move={black} last={black.ply === lastPly} />
                </>
              )}
            </li>
          ))}
        </ol>
      )}
    </section>
  )
}

/** One move in SAN; the last one is marked as the current step and drawn in bold. */
function MoveText({ move, last }: { move: PlayedMove; last: boolean }) {
  return last ? (
    <strong aria-current="step">{move.san}</strong>
  ) : (
    <span>{move.san}</span>
  )
}

export default MoveList
