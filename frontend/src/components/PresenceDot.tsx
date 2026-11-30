import type { Color } from '../api/game'
import { colorName } from '../chess/colors'

type PresenceDotProps = {
  /** The player this is about. */
  color: Color
  /** Whether they have the game open right now. */
  online: boolean
}

const ONLINE = '#2e7d32'
const OFFLINE = '#9e9e9e'

/**
 * Whether a player has the game open: "Black · online" with a green dot, or "Black · offline" with a grey one
 * (ADR 0016). The word says it too, so it doesn't depend on telling colors apart, and screen readers read the text
 * while the dot itself is hidden from them.
 */
function PresenceDot({ color, online }: PresenceDotProps) {
  return (
    <p style={{ display: 'flex', alignItems: 'center', gap: 6, margin: '4px 0' }}>
      <span
        aria-hidden="true"
        style={{
          display: 'inline-block',
          width: 10,
          height: 10,
          borderRadius: '50%',
          backgroundColor: online ? ONLINE : OFFLINE,
        }}
      />
      {colorName(color)} · {online ? 'online' : 'offline'}
    </p>
  )
}

export default PresenceDot
