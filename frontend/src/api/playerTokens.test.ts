import { afterEach, describe, expect, it, vi } from 'vitest'
import { clearPlayerTokensForTests, playerTokenFor, savePlayerToken } from './playerTokens'

const GAME = '41052abf-657d-4047-8741-e41cc9c17a9a'
const OTHER_GAME = 'c3f1d2e4-0000-4000-8000-000000000000'

afterEach(() => {
  vi.restoreAllMocks()
})

describe('player tokens', () => {
  it('reads back the token saved for a game', () => {
    savePlayerToken(GAME, 'token-a')

    expect(playerTokenFor(GAME)).toBe('token-a')
  })

  it('keeps the tokens of different games apart', () => {
    savePlayerToken(GAME, 'token-a')
    savePlayerToken(OTHER_GAME, 'token-b')

    expect(playerTokenFor(GAME)).toBe('token-a')
    expect(playerTokenFor(OTHER_GAME)).toBe('token-b')
    expect(JSON.parse(localStorage.getItem('chess.playerTokens') ?? '')).toEqual({
      [GAME]: 'token-a',
      [OTHER_GAME]: 'token-b',
    })
  })

  it('has no token for a game this browser does not play in', () => {
    savePlayerToken(GAME, 'token-a')

    expect(playerTokenFor(OTHER_GAME)).toBeUndefined()
    expect(playerTokenFor('toString')).toBeUndefined()
  })

  it.each(['not json', '"a string"', '["a", "list"]', '{"game": 42}', 'null'])(
    'reads a broken entry (%s) as no tokens, and saving replaces it',
    (stored) => {
      localStorage.setItem('chess.playerTokens', stored)

      expect(playerTokenFor(GAME)).toBeUndefined()

      savePlayerToken(GAME, 'token-a')
      expect(playerTokenFor(GAME)).toBe('token-a')
    },
  )

  it('reads nothing, without throwing, when the storage refuses to be read', () => {
    localStorage.setItem('chess.playerTokens', JSON.stringify({ [GAME]: 'token-a' }))
    vi.spyOn(Storage.prototype, 'getItem').mockImplementation(() => {
      throw new DOMException('The operation is insecure.', 'SecurityError')
    })

    expect(playerTokenFor(GAME)).toBeUndefined()
  })

  it('keeps the token in memory when the storage refuses to be written', () => {
    vi.spyOn(Storage.prototype, 'setItem').mockImplementation(() => {
      throw new DOMException('The quota has been exceeded.', 'QuotaExceededError')
    })

    expect(() => savePlayerToken(GAME, 'token-a')).not.toThrow()
    expect(playerTokenFor(GAME)).toBe('token-a')
  })

  it('keeps the token in memory when the storage refuses to be read', () => {
    vi.spyOn(Storage.prototype, 'getItem').mockImplementation(() => {
      throw new DOMException('The operation is insecure.', 'SecurityError')
    })

    savePlayerToken(GAME, 'token-a')

    expect(playerTokenFor(GAME)).toBe('token-a')
  })

  it('finds a token saved before the page was loaded again', () => {
    savePlayerToken(GAME, 'token-a')
    clearPlayerTokensForTests() // what a reload does to the memory

    expect(playerTokenFor(GAME)).toBe('token-a')
  })
})
