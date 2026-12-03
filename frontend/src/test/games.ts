import type { Game, GameList } from '../api/game'

// Games as the API returns them, for tests. Each test can change what it needs: `{ ...NEW_GAME, status: 'LEFT' }`.
// Each has the version the server would give it, one more per change since the start (ADR 0016): the game page only
// shows a game that is newer than the one it shows.

const ID = '41052abf-657d-4047-8741-e41cc9c17a9a'

// The players of the friend games below: TEST_USER (renderAt.tsx) plays White against a friend (ADR 0020).
const FRIEND_PLAYERS = { whitePlayer: 'serhat', blackPlayer: 'friend' }

/**
 * The list of a user who has no games yet. Test files whose tests show the start page answer `listGames` with it, since
 * the start page lists the user's games (#208).
 */
export const NO_GAMES: GameList = { games: [], hasMore: false }

/** A solo game that has just started; TEST_USER owns it and plays both sides. */
export const NEW_GAME: Game = {
  id: ID,
  version: 0,
  fen: 'rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1',
  sideToMove: 'WHITE',
  check: false,
  status: 'IN_PROGRESS',
  mode: 'SOLO',
  waitingForOpponent: false,
  whitePlayer: 'serhat',
  blackPlayer: 'serhat',
  invitedUser: null,
  winner: null,
  drawOfferedBy: null,
  timeControl: null,
  whiteTimeLeftMs: null,
  blackTimeLeftMs: null,
  runningClock: null,
  lastMove: null,
  // Most fixtures below keep this empty list; only the move list's tests read it.
  moves: [],
  legalMoves: ['e2e4', 'g1f3'],
  yourColor: null,
  youPlay: true,
}

/** A friend game just started for 'friend', as its creator sees it: they play White, and it waits for the friend. */
export const FRIEND_GAME_WAITING: Game = {
  ...NEW_GAME,
  mode: 'FRIEND',
  waitingForOpponent: true,
  blackPlayer: null,
  invitedUser: 'friend',
  legalMoves: [],
  yourColor: 'WHITE',
}

/** After 1. e4 f6 2. Qh5+, as the API answered it: Black is in check, and g7g6 is the only way out. */
export const GAME_IN_CHECK: Game = {
  ...NEW_GAME,
  version: 3,
  fen: 'rnbqkbnr/ppppp1pp/5p2/7Q/4P3/8/PPPP1PPP/RNB1KBNR b KQkq - 1 2',
  lastMove: 'd1h5',
  sideToMove: 'BLACK',
  check: true,
  legalMoves: ['g7g6'],
}

/** After 1. e4: Black to move. */
export const GAME_AFTER_E4: Game = {
  ...NEW_GAME,
  version: 1,
  fen: 'rnbqkbnr/pppppppp/8/8/4P3/8/PPPP1PPP/RNBQKBNR b KQkq e3 0 1',
  lastMove: 'e2e4',
  moves: [{ ply: 1, uci: 'e2e4', san: 'e4', fen: 'rnbqkbnr/pppppppp/8/8/4P3/8/PPPP1PPP/RNBQKBNR b KQkq e3 0 1' }],
  sideToMove: 'BLACK',
  legalMoves: ['e7e5', 'e7e6', 'g8f6', 'b8c6'],
}

/** A white pawn on e7 that promotes by moving to e8 or by capturing the black rook on d8. */
export const GAME_BEFORE_PROMOTION: Game = {
  ...NEW_GAME,
  version: 40,
  fen: '3r3k/4P3/8/8/8/8/8/4K3 w - - 0 1',
  legalMoves: ['e7e8q', 'e7e8r', 'e7e8b', 'e7e8n', 'e7d8q', 'e7d8r', 'e7d8b', 'e7d8n', 'e1d1', 'e1d2', 'e1e2'],
}

/** After the fool's mate (f2f3 e7e5 g2g4 d8h4), as the API answered it: Black has won. */
export const GAME_CHECKMATE: Game = {
  ...NEW_GAME,
  version: 4,
  fen: 'rnb1kbnr/pppp1ppp/8/4p3/6Pq/5P2/PPPPP2P/RNBQKBNR w KQkq - 1 3',
  lastMove: 'd8h4',
  sideToMove: 'WHITE',
  check: true,
  status: 'CHECKMATE',
  winner: 'BLACK',
  legalMoves: [],
}

/** Black to move with the king on h8, not in check, but every square around it covered: a draw. */
export const GAME_STALEMATE: Game = {
  ...NEW_GAME,
  version: 60,
  fen: '7k/5Q2/6K1/8/8/8/8/8 b - - 0 1',
  sideToMove: 'BLACK',
  status: 'STALEMATE',
  legalMoves: [],
}

/** A game that was left right at the start, as the API answers it. */
export const GAME_LEFT: Game = { ...NEW_GAME, version: 1, status: 'LEFT', legalMoves: [] }

/** A friend game whose invited user declined it, as its creator sees it: nobody took the second seat. */
export const GAME_DECLINED: Game = {
  ...NEW_GAME,
  version: 2,
  mode: 'FRIEND',
  status: 'DECLINED',
  waitingForOpponent: true,
  whitePlayer: 'serhat',
  blackPlayer: null,
  invitedUser: 'friend',
  yourColor: 'WHITE',
  legalMoves: [],
}

/** A friend game whose players agreed to a draw, as White (TEST_USER) sees it. */
export const GAME_DRAW_AGREED: Game = {
  ...NEW_GAME,
  ...FRIEND_PLAYERS,
  yourColor: 'WHITE',
  version: 4,
  mode: 'FRIEND',
  status: 'DRAW_AGREED',
  legalMoves: [],
}

/** A friend game in which White (TEST_USER) resigned, so Black won, as White sees it. */
export const GAME_RESIGNED: Game = {
  ...NEW_GAME,
  ...FRIEND_PLAYERS,
  yourColor: 'WHITE',
  version: 3,
  mode: 'FRIEND',
  status: 'RESIGNED',
  winner: 'BLACK',
  legalMoves: [],
}

/**
 * A timed friend game that Black lost on time after 1. e4: Black's clock reached zero, and White (TEST_USER) wins. As
 * White sees it.
 */
export const GAME_TIMEOUT: Game = {
  ...NEW_GAME,
  ...FRIEND_PLAYERS,
  yourColor: 'WHITE',
  version: 3,
  fen: 'rnbqkbnr/pppppppp/8/8/4P3/8/PPPP1PPP/RNBQKBNR b KQkq - 0 1',
  lastMove: 'e2e4',
  sideToMove: 'BLACK',
  mode: 'FRIEND',
  status: 'TIMEOUT',
  winner: 'WHITE',
  timeControl: { minutes: 3, incrementSeconds: 2 },
  whiteTimeLeftMs: 180_000,
  blackTimeLeftMs: 0,
  legalMoves: [],
}

/** After 1. e4 d5 2. exd5, as the API answered it: White has taken a pawn. */
export const GAME_AFTER_CAPTURE: Game = {
  ...NEW_GAME,
  version: 3,
  fen: 'rnbqkbnr/ppp1pppp/8/3P4/8/8/PPPP1PPP/RNBQKBNR b KQkq - 0 2',
  lastMove: 'e4d5',
  sideToMove: 'BLACK',
  legalMoves: ['d8d5', 'g8f6', 'c7c6'],
}
