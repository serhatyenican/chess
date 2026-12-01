import { ApiError } from './ApiError'
import type {
  ChangeGameRequest,
  Game,
  GameMode,
  PlayMoveRequest,
  StartGameRequest,
  TimeControl,
} from './game'
import { playerTokenFor, savePlayerToken } from './playerTokens'

// The client for the game endpoints (ADR 0010). Components call these functions and never `fetch` itself.
// Every function resolves to the game as the server now has it, or rejects with an ApiError.
//
// Player tokens (ADR 0015) are handled here, so components never see them: an answer that carries a new token has it
// saved, and every request for a game sends this browser's token for that game, if it has one.

/**
 * Starts a new game: `POST /api/games`. Without a mode it sends no body, which the server takes as a solo game.
 * A friend game may have a time control (ADR 0018); without one it has no time limit. For a friend game, the answer
 * makes this browser its first player and its token is saved.
 */
export function startGame(mode?: GameMode, timeControl?: TimeControl): Promise<Game> {
  if (mode === undefined) {
    return request('/api/games', { method: 'POST' })
  }
  // JSON.stringify leaves out a timeControl that is undefined, so a game without a time limit sends only its mode.
  return request('/api/games', jsonBody('POST', { mode, timeControl } satisfies StartGameRequest))
}

/** Loads a game, e.g. when its link is opened again: `GET /api/games/{id}`. */
export function getGame(id: string): Promise<Game> {
  return request(gamePath(id), {}, id)
}

/** Joins a friend game as its second player: `POST /api/games/{id}/players`. The new token is saved. */
export function joinGame(id: string): Promise<Game> {
  return request(`${gamePath(id)}/players`, { method: 'POST' }, id)
}

/** Plays a move in UCI notation, e.g. "e2e4" or "e7e8q": `POST /api/games/{id}/moves`. */
export function playMove(id: string, move: string): Promise<Game> {
  return request(`${gamePath(id)}/moves`, jsonBody('POST', { move } satisfies PlayMoveRequest), id)
}

/** Leaves a game in progress: `PATCH /api/games/{id}` with status LEFT. */
export function leaveGame(id: string): Promise<Game> {
  return request(gamePath(id), jsonBody('PATCH', { status: 'LEFT' } satisfies ChangeGameRequest), id)
}

/**
 * Takes back the last move of a solo game (#176): `DELETE /api/games/{id}/moves/{ply}`. The ply names the move, so a
 * request sent twice takes back only one; the server refuses the second.
 */
export function undoMove(id: string, ply: number): Promise<Game> {
  return request(`${gamePath(id)}/moves/${ply}`, { method: 'DELETE' }, id)
}

/** Resigns a friend game, so the opponent wins: `PATCH /api/games/{id}` with status RESIGNED (ADR 0017). */
export function resignGame(id: string): Promise<Game> {
  return request(gamePath(id), jsonBody('PATCH', { status: 'RESIGNED' } satisfies ChangeGameRequest), id)
}

/** Offers the opponent a draw: `POST /api/games/{id}/draw-offer` (ADR 0017). */
export function offerDraw(id: string): Promise<Game> {
  return request(`${gamePath(id)}/draw-offer`, { method: 'POST' }, id)
}

/**
 * Removes the open draw offer: `DELETE /api/games/{id}/draw-offer`. The offerer withdraws it this way, and the other
 * player declines it (ADR 0017).
 */
export function cancelDrawOffer(id: string): Promise<Game> {
  return request(`${gamePath(id)}/draw-offer`, { method: 'DELETE' }, id)
}

/** Accepts the opponent's draw offer, which ends the game: `PATCH /api/games/{id}` with status DRAW_AGREED. */
export function acceptDraw(id: string): Promise<Game> {
  return request(gamePath(id), jsonBody('PATCH', { status: 'DRAW_AGREED' } satisfies ChangeGameRequest), id)
}

// RequestInit allows several forms of headers; ours are always a plain object, so a header can be added to them.
type Init = Omit<RequestInit, 'headers'> & { headers?: Record<string, string> }

// The id comes from the page's URL, so it is encoded: a stray "/" or "?" can't change which endpoint is called.
function gamePath(id: string): string {
  return `/api/games/${encodeURIComponent(id)}`
}

function jsonBody(method: string, body: unknown): Init {
  return {
    method,
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(body),
  }
}

/**
 * Sends the request and reads the game from the answer. For a request about an existing game, `gameId` names it, so
 * this browser's token for it goes along as `Authorization: Bearer <token>`.
 */
async function request(path: string, init: Init, gameId?: string): Promise<Game> {
  const game = await send(path, withPlayerToken(init, gameId))
  if (game.playerToken) {
    savePlayerToken(game.id, game.playerToken)
  }
  return game
}

function withPlayerToken(init: Init, gameId: string | undefined): Init {
  const token = gameId === undefined ? undefined : playerTokenFor(gameId)
  if (token === undefined) {
    return init
  }
  return { ...init, headers: { ...init.headers, Authorization: `Bearer ${token}` } }
}

async function send(path: string, init: Init): Promise<Game> {
  let response: Response
  try {
    response = await fetch(path, init)
  } catch (cause) {
    throw ApiError.network(cause)
  }
  if (!response.ok) {
    throw await ApiError.fromResponse(response)
  }
  try {
    // Trusted, not validated: the backend is ours, and its tests pin the shape of GameResponse.
    return (await response.json()) as Game
  } catch (cause) {
    throw ApiError.invalidBody(response, cause)
  }
}
