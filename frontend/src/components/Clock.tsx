import type { Color } from '../api/game'
import { formatClock, LOW_TIME_MS } from '../chess/clocks'
import { colorName } from '../chess/colors'

type ClockProps = {
  /** The side whose time this is. */
  color: Color
  /** Its time left in milliseconds. */
  timeLeftMs: number
  /** Whether this clock is the one running. */
  running: boolean
}

const LOW_TIME = '#c62828'

/**
 * One side's clock, e.g. "2:57" (ADR 0018). The running clock is bold on a shaded background, and a clock under ten
 * seconds is red. As a timer with the side's name, screen readers (and tests) know whose clock it is.
 */
function Clock({ color, timeLeftMs, running }: ClockProps) {
  const low = timeLeftMs < LOW_TIME_MS
  return (
    <span
      role="timer"
      aria-label={`${colorName(color)}'s clock`}
      style={{
        fontFamily: 'monospace',
        fontSize: '1.25em',
        padding: '2px 8px',
        borderRadius: 4,
        fontWeight: running ? 700 : 400,
        backgroundColor: running ? 'var(--color-hover)' : 'transparent',
        color: low ? LOW_TIME : 'inherit',
      }}
    >
      {formatClock(timeLeftMs)}
    </span>
  )
}

export default Clock
