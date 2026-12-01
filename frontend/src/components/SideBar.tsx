import type { Color } from '../api/game'
import type { Captures } from '../chess/capturedPieces'
import CapturedPieces from './CapturedPieces'
import Clock from './Clock'
import PresenceDot from './PresenceDot'

type SideBarProps = {
  /** The side this row is about. */
  color: Color
  /** Whether its player has the game open, or undefined when that isn't shown (see presenceShown). */
  online: boolean | undefined
  /** The pieces this side has taken. */
  captures: Captures
  /** This side's points minus the opponent's. */
  lead: number
  /** This side's time left in milliseconds, or undefined in a game without a time limit. */
  timeLeftMs: number | undefined
  /** Whether this side's clock is running. */
  running: boolean
}

/**
 * One side's row next to the board, above it for the side at the top and below it for the side at the bottom: whether
 * its player is online, its clock, and the pieces it has taken.
 */
function SideBar({ color, online, captures, lead, timeLeftMs, running }: SideBarProps) {
  return (
    <div style={{ display: 'flex', alignItems: 'center', gap: 12, maxWidth: 560, minHeight: 32 }}>
      {online !== undefined && <PresenceDot color={color} online={online} />}
      {timeLeftMs !== undefined && <Clock color={color} timeLeftMs={timeLeftMs} running={running} />}
      <CapturedPieces by={color} captures={captures} lead={lead} />
    </div>
  )
}

export default SideBar
