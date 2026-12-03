import type { components } from './schema'

// The game as every game endpoint returns it. The types come from the backend's OpenAPI spec (ADR 0012), generated
// into schema.ts by `npm run api:types`, so they follow the Java records instead of being a copy of them.
// The rest of the frontend imports these names, not schema.ts, so it doesn't depend on the generated file's layout.

export type Game = components['schemas']['GameResponse']

export type Color = Game['sideToMove']

export type GameStatus = Game['status']

// Taken from the answer rather than the request, whose `mode` may also be null (meaning SOLO).
export type GameMode = Game['mode']

/** One move of a game (#233): its ply, UCI for the board, SAN for reading, and the position after it. */
export type PlayedMove = components['schemas']['PlayedMove']

/** Minutes per side, plus seconds added after each move (ADR 0018). */
export type TimeControl = components['schemas']['TimeControl']

/** One page of the logged-in user's games (#207): `GET /api/games`. */
export type GameList = components['schemas']['GameListResponse']

/** One of the logged-in user's games, as the list of their games shows it. */
export type GameSummary = components['schemas']['GameSummary']

/** A friend game that waits for the logged-in user to join it (#225): `GET /api/invites`. */
export type Invite = components['schemas']['Invite']

/** The logged-in user's invites. */
export type InviteList = components['schemas']['InviteListResponse']

/** A user the logged-in user played a friend game with (#210). */
export type Opponent = components['schemas']['Opponent']

/** The logged-in user's recent opponents: `GET /api/opponents`. */
export type OpponentList = components['schemas']['OpponentListResponse']

// The request bodies. games.ts checks its bodies against these with `satisfies`, so a renamed field fails the build.

export type StartGameRequest = components['schemas']['StartGameRequest']

export type PlayMoveRequest = components['schemas']['PlayMoveRequest']

export type ChangeGameRequest = components['schemas']['ChangeGameRequest']

/**
 * Which players of a friend game have it open right now, pushed to `/topic/games/{id}/presence` (ADR 0016).
 * Written by hand: springdoc only describes REST answers, and this is a push. It mirrors the Java record
 * `org.srt.chess.game.Presence`.
 */
export type Presence = { whiteOnline: boolean; blackOnline: boolean }
