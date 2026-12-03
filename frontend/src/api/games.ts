import type {
  ChangeGameRequest,
  Game,
  GameList,
  GameMode,
  Invite,
  InviteList,
  Opponent,
  OpponentList,
  PlayMoveRequest,
  StartGameRequest,
  TimeControl,
} from './game'
import { type Init, jsonBody, send } from './http'

// The client for the game endpoints (ADR 0010). Components call these functions and never `fetch` itself; the
// requests go out through http.ts, which adds the CSRF token.
// Every function but the list ones resolves to the game as the server now has it, or rejects with an ApiError. The
// server knows who is asking from the login, so `yourColor` and `youPlay` in each answer are about the logged-in user
// (ADR 0020).

/** What to start: everything left out means a solo game. */
export type StartGameOptions = {
  /** The kind of game; without one, the server starts a solo game. */
  mode?: GameMode
  /** The time control of a friend game (ADR 0018); without one, the game has no time limit. */
  timeControl?: TimeControl
  /** The username of the only user who may join a friend game (ADR 0021). */
  opponent?: string
}

/**
 * Starts a new game: `POST /api/games`. Without a mode it sends no body, which the server takes as a solo game.
 * A friend game may have a time control (ADR 0018) and an opponent, the only user who may join it (ADR 0021). The
 * logged-in user becomes the game's first player: the owner of a solo game, or a player of a friend game with a random
 * color.
 */
export function startGame({ mode, timeControl, opponent }: StartGameOptions = {}): Promise<Game> {
  if (mode === undefined) {
    return request('/api/games', { method: 'POST' })
  }
  // JSON.stringify leaves out fields that are undefined, so only the ones given are sent.
  return request('/api/games', jsonBody('POST', { mode, timeControl, opponent } satisfies StartGameRequest))
}

/** Loads the friend games that wait for the logged-in user to join them, the newest first: `GET /api/invites`. */
export async function listInvites(): Promise<Invite[]> {
  const list = await send<InviteList>('/api/invites')
  return list.invites
}

/**
 * Loads the users the logged-in user played a friend game with, the most recent first: `GET /api/opponents` (#210).
 */
export async function listOpponents(): Promise<Opponent[]> {
  const list = await send<OpponentList>('/api/opponents')
  return list.opponents
}

/**
 * Loads the first page of the logged-in user's games: `GET /api/games` (#207). Only the games they play, ongoing
 * first, then the one that changed last first.
 */
export function listGames(): Promise<GameList> {
  return send<GameList>('/api/games')
}

/** Loads a game, e.g. when its link is opened again: `GET /api/games/{id}`. */
export function getGame(id: string): Promise<Game> {
  return request(gamePath(id), {})
}

/** Joins a friend game as its second player: `POST /api/games/{id}/players`. */
export function joinGame(id: string): Promise<Game> {
  return request(`${gamePath(id)}/players`, { method: 'POST' })
}

/** Plays a move in UCI notation, e.g. "e2e4" or "e7e8q": `POST /api/games/{id}/moves`. */
export function playMove(id: string, move: string): Promise<Game> {
  return request(`${gamePath(id)}/moves`, jsonBody('POST', { move } satisfies PlayMoveRequest))
}

/**
 * Declines an invite: `PATCH /api/games/{id}` with status DECLINED (ADR 0021). Only the invited user may, while the
 * game waits for them.
 */
export function declineGame(id: string): Promise<Game> {
  return request(gamePath(id), jsonBody('PATCH', { status: 'DECLINED' } satisfies ChangeGameRequest))
}

/** Leaves a game in progress: `PATCH /api/games/{id}` with status LEFT. */
export function leaveGame(id: string): Promise<Game> {
  return request(gamePath(id), jsonBody('PATCH', { status: 'LEFT' } satisfies ChangeGameRequest))
}

/**
 * Takes back the last move of a solo game (#176): `DELETE /api/games/{id}/moves/{ply}`. The ply names the move, so a
 * request sent twice takes back only one; the server refuses the second.
 */
export function undoMove(id: string, ply: number): Promise<Game> {
  return request(`${gamePath(id)}/moves/${ply}`, { method: 'DELETE' })
}

/** Resigns a friend game, so the opponent wins: `PATCH /api/games/{id}` with status RESIGNED (ADR 0017). */
export function resignGame(id: string): Promise<Game> {
  return request(gamePath(id), jsonBody('PATCH', { status: 'RESIGNED' } satisfies ChangeGameRequest))
}

/** Offers the opponent a draw: `POST /api/games/{id}/draw-offer` (ADR 0017). */
export function offerDraw(id: string): Promise<Game> {
  return request(`${gamePath(id)}/draw-offer`, { method: 'POST' })
}

/**
 * Removes the open draw offer: `DELETE /api/games/{id}/draw-offer`. The offerer withdraws it this way, and the other
 * player declines it (ADR 0017).
 */
export function cancelDrawOffer(id: string): Promise<Game> {
  return request(`${gamePath(id)}/draw-offer`, { method: 'DELETE' })
}

/** Accepts the opponent's draw offer, which ends the game: `PATCH /api/games/{id}` with status DRAW_AGREED. */
export function acceptDraw(id: string): Promise<Game> {
  return request(gamePath(id), jsonBody('PATCH', { status: 'DRAW_AGREED' } satisfies ChangeGameRequest))
}

// The id comes from the page's URL, so it is encoded: a stray "/" or "?" can't change which endpoint is called.
function gamePath(id: string): string {
  return `/api/games/${encodeURIComponent(id)}`
}

/**
 * Sends the request and reads the game from the answer. Who plays which side follows from the login, which the session
 * cookie carries (ADR 0020).
 */
function request(path: string, init: Init): Promise<Game> {
  return send<Game>(path, init)
}
