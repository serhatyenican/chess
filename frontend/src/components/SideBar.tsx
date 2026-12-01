import type { ReactNode } from 'react'
import type { Color } from '../api/game'
import type { Captures } from '../chess/capturedPieces'
import CapturedPieces from './CapturedPieces'
import PresenceDot from './PresenceDot'

type SideBarProps = {
  /** The side this row is about. */
  color: Color
  /** The username of the player of this side, or undefined where none is shown: a solo game, or a free seat. */
  name?: string
  /** Whether its player has the game open, or undefined when that isn't shown (see presenceShown). */
  online: boolean | undefined
  /** The pieces this side has taken. */
  captures: Captures
  /** This side's points minus the opponent's. */
  lead: number
  /**
   * This side's clock, drawn by the page: it counts down in a component of its own, so only the clock is drawn again
   * on every tick, not the row or the page around it.
   */
  clock: ReactNode
}

/**
 * One side's row next to the board, above it for the side at the top and below it for the side at the bottom: whether
 * its player is online, who plays it, its clock, and the pieces it has taken.
 */
function SideBar({ color, name, online, captures, lead, clock }: SideBarProps) {
  return (
    <div style={{ display: 'flex', alignItems: 'center', gap: 12, maxWidth: 560, minHeight: 32 }}>
      {online !== undefined && <PresenceDot color={color} online={online} />}
      {name !== undefined && <strong>{name}</strong>}
      {clock}
      <CapturedPieces by={color} captures={captures} lead={lead} />
    </div>
  )
}

export default SideBar
