import type { Color } from '../api/game'
import { formatClock, LOW_TIME_MS } from '../chess/clocks'
import { colorName } from '../chess/colors'
import styles from './Clock.module.css'

type ClockProps = {
  /** The side whose time this is. */
  color: Color
  /** Its time left in milliseconds. */
  timeLeftMs: number
  /** Whether this clock is the one running. */
  running: boolean
}

/**
 * One side's clock, e.g. "2:57" (ADR 0018). The running clock is white on the accent color, and a clock under ten
 * seconds is red. As a timer with the side's name, screen readers (and tests) know whose clock it is.
 */
function Clock({ color, timeLeftMs, running }: ClockProps) {
  const low = timeLeftMs < LOW_TIME_MS
  return (
    <span
      role="timer"
      aria-label={`${colorName(color)}'s clock`}
      className={styles.clock}
      // Its state as attributes, which the CSS styles and the tests check: running, and low on time.
      data-running={running || undefined}
      data-low={low || undefined}
    >
      {formatClock(timeLeftMs)}
    </span>
  )
}

export default Clock
