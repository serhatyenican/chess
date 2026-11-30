// The player tokens this browser holds, one per friend game it plays in (ADR 0015). The server returns a token only
// once, when the player starts or joins a game, so it is kept in localStorage: the browser's small key-value store
// for this website, which survives closing the browser but not "clear site data", and which other websites can't read.
//
// All tokens live under one key as JSON, `{ [gameId]: token }`, so they are easy to find in the browser's dev tools.
//
// localStorage can throw: Safari's private windows used to, and a user can block storage for a site. Every access
// is caught, and a missing or broken store simply reads as "no tokens". Each token is also kept in memory for as long
// as the page is open, so without storage the player can still play until they reload the page, and watch after
// that; the app never crashes over it.

const KEY = 'chess.playerTokens'

type Tokens = Record<string, string>

// The tokens saved since the page was loaded. Like a static field in Java, it lives as long as the module, which in
// the browser means until the page is reloaded.
const inMemory = new Map<string, string>()

/** Returns this browser's token for the game, or undefined if it doesn't play in it. */
export function playerTokenFor(gameId: string): string | undefined {
  const saved = inMemory.get(gameId)
  if (saved !== undefined) {
    return saved
  }
  const tokens = readAll()
  return Object.hasOwn(tokens, gameId) ? tokens[gameId] : undefined
}

/** Remembers the token for the game, next to the tokens of other games. */
export function savePlayerToken(gameId: string, token: string): void {
  inMemory.set(gameId, token)
  try {
    localStorage.setItem(KEY, JSON.stringify({ ...readAll(), [gameId]: token }))
  } catch {
    // Storage is blocked or full: the token is kept in memory only, and lost after a reload, as described above.
  }
}

/**
 * Forgets the tokens kept in memory. Only for tests: the memory outlives a single test, like localStorage does, so
 * `src/test/setup.ts` clears both after each one.
 */
export function clearPlayerTokensForTests(): void {
  inMemory.clear()
}

function readAll(): Tokens {
  try {
    const stored: unknown = JSON.parse(localStorage.getItem(KEY) ?? '{}')
    return isTokens(stored) ? stored : {}
  } catch {
    // Storage is blocked, or the entry isn't JSON (e.g. edited by hand): treat it as empty.
    return {}
  }
}

// Something else may have written under our key, so the shape is checked rather than trusted.
function isTokens(value: unknown): value is Tokens {
  return (
    typeof value === 'object' &&
    value !== null &&
    !Array.isArray(value) &&
    Object.values(value).every((token) => typeof token === 'string')
  )
}
