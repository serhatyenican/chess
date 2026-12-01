import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { ApiError } from './ApiError'
import type { Game } from './game'
import {
  acceptDraw,
  cancelDrawOffer,
  getGame,
  joinGame,
  leaveGame,
  offerDraw,
  playMove,
  resignGame,
  startGame,
  undoMove,
} from './games'
import { playerTokenFor, savePlayerToken } from './playerTokens'
import { NEW_GAME as GAME } from '../test/games'

const ID = GAME.id

const fetchMock = vi.fn<typeof fetch>()

beforeEach(() => {
  vi.stubGlobal('fetch', fetchMock)
})

afterEach(() => {
  vi.unstubAllGlobals()
  fetchMock.mockReset()
})

function respondWith(status: number, body: unknown, contentType = 'application/json') {
  fetchMock.mockResolvedValue(
    new Response(JSON.stringify(body), { status, headers: { 'Content-Type': contentType } }),
  )
}

/** An error answer as Spring sends it (checked against the running backend). */
function problem(status: number, title: string, detail: string) {
  respondWith(status, { detail, status, title }, 'application/problem+json')
}

/** The URL and options of the one fetch call made. */
function sentRequest() {
  expect(fetchMock).toHaveBeenCalledOnce()
  const [url, init] = fetchMock.mock.calls[0]
  return { url, method: init?.method ?? 'GET', headers: init?.headers, body: init?.body }
}

describe('the game endpoints', () => {
  it('startGame posts to the games collection', async () => {
    respondWith(201, GAME)

    await expect(startGame()).resolves.toEqual(GAME)
    expect(sentRequest()).toMatchObject({ url: '/api/games', method: 'POST', body: undefined })
  })

  it('getGame loads the game by its id', async () => {
    respondWith(200, GAME)

    await expect(getGame(ID)).resolves.toEqual(GAME)
    expect(sentRequest()).toMatchObject({ url: `/api/games/${ID}`, method: 'GET' })
  })

  it('playMove posts the move as JSON', async () => {
    respondWith(201, GAME)

    await expect(playMove(ID, 'e7e8q')).resolves.toEqual(GAME)
    expect(sentRequest()).toEqual({
      url: `/api/games/${ID}/moves`,
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: '{"move":"e7e8q"}',
    })
  })

  it('leaveGame patches the status to LEFT', async () => {
    const left: Game = { ...GAME, status: 'LEFT', legalMoves: [] }
    respondWith(200, left)

    await expect(leaveGame(ID)).resolves.toEqual(left)
    expect(sentRequest()).toEqual({
      url: `/api/games/${ID}`,
      method: 'PATCH',
      headers: { 'Content-Type': 'application/json' },
      body: '{"status":"LEFT"}',
    })
  })

  it('resignGame patches the status to RESIGNED', async () => {
    const resigned: Game = { ...GAME, mode: 'FRIEND', status: 'RESIGNED', winner: 'BLACK', legalMoves: [] }
    respondWith(200, resigned)

    await expect(resignGame(ID)).resolves.toEqual(resigned)
    expect(sentRequest()).toEqual({
      url: `/api/games/${ID}`,
      method: 'PATCH',
      headers: { 'Content-Type': 'application/json' },
      body: '{"status":"RESIGNED"}',
    })
  })

  it('offerDraw posts to the draw offer without a body', async () => {
    const offered: Game = { ...GAME, mode: 'FRIEND', drawOfferedBy: 'WHITE' }
    respondWith(201, offered)

    await expect(offerDraw(ID)).resolves.toEqual(offered)
    expect(sentRequest()).toMatchObject({ url: `/api/games/${ID}/draw-offer`, method: 'POST', body: undefined })
  })

  it('undoMove deletes the move with this number', async () => {
    respondWith(200, GAME)

    await expect(undoMove(ID, 3)).resolves.toEqual(GAME)
    expect(sentRequest()).toMatchObject({ url: `/api/games/${ID}/moves/3`, method: 'DELETE', body: undefined })
  })

  it('cancelDrawOffer deletes the draw offer', async () => {
    const cancelled: Game = { ...GAME, mode: 'FRIEND' }
    respondWith(200, cancelled)

    await expect(cancelDrawOffer(ID)).resolves.toEqual(cancelled)
    expect(sentRequest()).toMatchObject({ url: `/api/games/${ID}/draw-offer`, method: 'DELETE', body: undefined })
  })

  it('acceptDraw patches the status to DRAW_AGREED', async () => {
    const agreed: Game = { ...GAME, mode: 'FRIEND', status: 'DRAW_AGREED', legalMoves: [] }
    respondWith(200, agreed)

    await expect(acceptDraw(ID)).resolves.toEqual(agreed)
    expect(sentRequest()).toEqual({
      url: `/api/games/${ID}`,
      method: 'PATCH',
      headers: { 'Content-Type': 'application/json' },
      body: '{"status":"DRAW_AGREED"}',
    })
  })

  it('encodes the id, so it stays one path segment', async () => {
    respondWith(200, GAME)

    await getGame('a/b?c')

    expect(sentRequest().url).toBe('/api/games/a%2Fb%3Fc')
  })
})

describe('player tokens', () => {
  const TOKEN = 'creator-token-0123456789abcdefghijklmnopqrstu'
  const FRIEND_GAME: Game = {
    ...GAME,
    mode: 'FRIEND',
    waitingForOpponent: true,
    legalMoves: [],
    yourColor: 'WHITE',
    playerToken: TOKEN,
  }

  it('startGame with a mode sends it as JSON', async () => {
    respondWith(201, FRIEND_GAME)

    await startGame('FRIEND')

    expect(sentRequest()).toEqual({
      url: '/api/games',
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: '{"mode":"FRIEND"}',
    })
  })

  it('startGame with a time control sends it too', async () => {
    respondWith(201, FRIEND_GAME)

    await startGame('FRIEND', { minutes: 3, incrementSeconds: 2 })

    expect(sentRequest()).toMatchObject({ body: '{"mode":"FRIEND","timeControl":{"minutes":3,"incrementSeconds":2}}' })
  })

  it('startGame saves the token of a new friend game', async () => {
    respondWith(201, FRIEND_GAME)

    await startGame('FRIEND')

    expect(playerTokenFor(ID)).toBe(TOKEN)
  })

  it('joinGame posts to the players of the game and saves the new token', async () => {
    respondWith(201, { ...FRIEND_GAME, waitingForOpponent: false, yourColor: 'BLACK', playerToken: 'joiner-token' })

    await joinGame(ID)

    expect(sentRequest()).toMatchObject({ url: `/api/games/${ID}/players`, method: 'POST' })
    expect(playerTokenFor(ID)).toBe('joiner-token')
  })

  it('saves nothing for an answer without a token', async () => {
    respondWith(201, GAME)

    await startGame()

    expect(playerTokenFor(ID)).toBeUndefined()
  })

  it.each([
    ['getGame', () => getGame(ID)],
    ['joinGame', () => joinGame(ID)],
    ['playMove', () => playMove(ID, 'e2e4')],
    ['leaveGame', () => leaveGame(ID)],
  ])('%s sends the stored token for the game', async (_, call) => {
    savePlayerToken(ID, TOKEN)
    respondWith(200, GAME)

    await call()

    expect(sentRequest().headers).toMatchObject({ Authorization: `Bearer ${TOKEN}` })
  })

  it('keeps the JSON content type next to the token', async () => {
    savePlayerToken(ID, TOKEN)
    respondWith(201, GAME)

    await playMove(ID, 'e2e4')

    expect(sentRequest().headers).toEqual({
      'Content-Type': 'application/json',
      Authorization: `Bearer ${TOKEN}`,
    })
  })

  it.each([
    ['no token is stored', () => {}],
    ['only another game has a token', () => savePlayerToken('another-game', TOKEN)],
  ])('sends no Authorization header when %s', async (_, store) => {
    store()
    respondWith(200, GAME)

    await getGame(ID)

    expect(sentRequest().headers ?? {}).not.toHaveProperty('Authorization')
  })

  it('startGame never sends a token, since the game is new', async () => {
    savePlayerToken(ID, TOKEN)
    respondWith(201, GAME)

    await startGame('FRIEND')

    expect(sentRequest().headers).not.toHaveProperty('Authorization')
  })
})

describe('errors', () => {
  it.each([
    [404, 'Game not found', `No game with id ${ID}`],
    [409, 'Game over', `Game ${ID} has already ended: LEFT`],
    [422, 'Illegal move', 'The move e2e5 is not legal in this position'],
  ])('a %i problem detail becomes an ApiError with its status, title and detail', async (status, title, detail) => {
    problem(status, title, detail)

    const error = await playMove(ID, 'e2e5').catch((e: unknown) => e)

    expect(error).toBeInstanceOf(ApiError)
    expect(error).toMatchObject({ status, title, detail })
  })

  it('an error answer without a problem detail still gives its status', async () => {
    fetchMock.mockResolvedValue(new Response('Oops', { status: 500, statusText: 'Internal Server Error' }))

    await expect(getGame(ID)).rejects.toMatchObject({
      status: 500,
      title: 'Internal Server Error',
      detail: 'The server answered with status 500.',
    })
  })

  // What Vite's dev server answers when Spring isn't running.
  it.each([502, 503, 504])('a %i without a problem detail means the server is unreachable', async (status) => {
    fetchMock.mockResolvedValue(new Response('', { status, headers: { 'Content-Type': 'text/plain' } }))

    await expect(getGame(ID)).rejects.toMatchObject({
      status,
      title: 'Network error',
      detail: 'Could not reach the server. Check that it is running.',
    })
  })

  it('a gateway status with a problem detail keeps the server\'s text', async () => {
    problem(503, 'Service Unavailable', 'Down for maintenance')

    await expect(getGame(ID)).rejects.toMatchObject({ status: 503, title: 'Service Unavailable' })
  })

  it('a network failure becomes an ApiError without a status', async () => {
    const cause = new TypeError('Failed to fetch')
    fetchMock.mockRejectedValue(cause)

    await expect(startGame()).rejects.toMatchObject({ status: null, title: 'Network error', cause })
  })

  it('a successful answer that is not JSON becomes an ApiError', async () => {
    fetchMock.mockResolvedValue(new Response('<html>', { status: 200 }))

    await expect(getGame(ID)).rejects.toMatchObject({ status: 200, title: 'Invalid response' })
  })
})
