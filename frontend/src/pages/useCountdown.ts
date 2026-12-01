import { useEffect, useState } from 'react'
import type { Game } from '../api/game'
import { type TimesLeft, timesLeft } from '../chess/clocks'

/** How often a running clock is drawn again: ten times a second, so the tenths under ten seconds move smoothly. */
const TICK_MS = 100

/**
 * Both sides' time left, with the running clock counting down from the moment this version of the game was shown
 * (ADR 0018). Each new version, from a REST answer or a push, starts over from the server's values, so the server
 * stays the truth. A clock stops at zero and waits for the server to end the game; the browser never ends it. Null
 * for a game without a time limit.
 */
export function useCountdown(game: Game): TimesLeft | null {
  // The version, not the game object: a REST answer that only adds the page's own color is a new object with the
  // same, older times, which must not restart the countdown.
  const version = `${game.id}:${game.version}`
  const running = game.runningClock !== null
  // The time passed, together with the version it was measured for: a new version counts from zero at once.
  const [elapsed, setElapsed] = useState({ version, ms: 0 })

  useEffect(() => {
    if (!running) {
      return
    }
    const startedAt = performance.now()
    // Measured from the start each time rather than added up per tick: browsers slow down timers in background tabs,
    // and the clock must still be right when the tab comes back.
    const timer = setInterval(() => setElapsed({ version, ms: performance.now() - startedAt }), TICK_MS)
    return () => clearInterval(timer)
  }, [version, running])

  return timesLeft(game, elapsed.version === version ? elapsed.ms : 0)
}
