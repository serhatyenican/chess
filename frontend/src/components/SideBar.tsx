import type { ReactNode } from 'react'
import type { Color } from '../api/game'
import type { Captures } from '../chess/capturedPieces'
import CapturedPieces from './CapturedPieces'
import PresenceDot from './PresenceDot'
import styles from './SideBar.module.css'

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
 * its player is online, who plays it, the pieces it has taken, and its clock at the right end.
 */
function SideBar({ color, name, online, captures, lead, clock }: SideBarProps) {
  return (
    <div className={styles.bar}>
      {online !== undefined && <PresenceDot color={color} online={online} />}
      {name !== undefined && <strong>{name}</strong>}
      <CapturedPieces by={color} captures={captures} lead={lead} />
      <span className={styles.clock}>{clock}</span>
    </div>
  )
}

export default SideBar
