import type { Color } from '../api/game'
import { colorName } from '../chess/colors'
import styles from './PresenceDot.module.css'

type PresenceDotProps = {
  /** The player this is about. */
  color: Color
  /** Whether they have the game open right now. */
  online: boolean
}

/**
 * Whether a player has the game open: "Black · online" with a green dot, or "Black · offline" with a grey one
 * (ADR 0016). The word says it too, so it doesn't depend on telling colors apart, and screen readers read the text
 * while the dot itself is hidden from them.
 */
function PresenceDot({ color, online }: PresenceDotProps) {
  return (
    <p className={styles.presence}>
      <span aria-hidden="true" className={online ? `${styles.dot} ${styles.online}` : styles.dot} />
      {colorName(color)} · {online ? 'online' : 'offline'}
    </p>
  )
}

export default PresenceDot
