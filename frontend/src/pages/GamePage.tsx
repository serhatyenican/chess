import { useEffect, useState } from 'react'
import { Link, useParams } from 'react-router'
import { ApiError } from '../api/ApiError'
import type { Color, Game, Presence, GameStatus as Status } from '../api/game'
import {
  acceptDraw,
  cancelDrawOffer,
  getGame,
  joinGame,
  leaveGame,
  offerDraw,
  playMove,
  resignGame,
  undoMove,
} from '../api/games'
import { useLiveGame } from '../api/useLiveGame'
import { capturedPieces } from '../chess/capturedPieces'
import { colorName, opponent } from '../chess/colors'
import { pliesPlayed } from '../chess/moves'
import Clock from '../components/Clock'
import ConfirmDialog from '../components/ConfirmDialog'
import DrawOffer from '../components/DrawOffer'
import GameBoard from '../components/GameBoard'
import ShareLink from '../components/ShareLink'
import SideBar from '../components/SideBar'
import StartGameButton from '../components/StartGameButton'
import { useLogin } from '../login/login'
import { applyUpdate, type UpdateSource } from './gameUpdates'
import { useCountdown } from './useCountdown'
import {
  boardSide,
  canMoveNow,
  canUndo,
  drawOfferView,
  type EndAction,
  endAction,
  presenceShown,
  type Viewer,
  viewerOf,
} from './viewer'

/**
 * What the page shows. One type with a case per situation, so impossible mixes such as "loading, but with an error"
 * can't happen. TypeScript only lets the code read `game` after checking that `kind` is 'loaded'.
 */
type PageState =
  | { kind: 'loading' }
  | { kind: 'loaded'; game: Game }
  | { kind: 'notFound' }
  | { kind: 'failed'; message: string }

/**
 * Both mean that there is no game behind the link: 404 for an unknown id, 400 for one that isn't a UUID at all (a
 * typo, or a link cut off when copied). Loading a game sends nothing but the id, so a 400 can't mean anything else.
 */
const NOT_FOUND_STATUSES: (number | null)[] = [400, 404]

/**
 * What each way to end a game early looks like and sends: its button, the question that confirms it, and its request.
 * A `Record` over `EndAction` must have an entry for each, like an `EnumMap` that the compiler checks is complete.
 */
const END_ACTIONS: Record<
  EndAction,
  { label: string; question: string; message: string; send: (id: string) => Promise<Game> }
> = {
  leave: {
    label: 'Leave game',
    question: 'Leave this game?',
    message: "The game ends here and can't be continued. Its link still shows the final position.",
    send: leaveGame,
  },
  resign: {
    label: 'Resign',
    question: 'Resign this game?',
    message: "Your opponent wins. The game ends here and can't be continued.",
    send: resignGame,
  },
}

/** The game page, opened by a game's link: loads the game and shows its position. */
function GamePage() {
  // The route only matches with an id, so it is always there.
  const id = useParams().id!

  // The key gives each game its own GameView: when the id changes, React creates a new one, which starts loading
  // again, instead of keeping the previous game's state.
  return <GameView key={id} id={id} />
}

function GameView({ id }: { id: string }) {
  const [state, setState] = useState<PageState>({ kind: 'loading' })

  // Loading the game is a side effect, so it runs after React has drawn the page.
  useEffect(() => {
    // Set by the cleanup below, so an answer that arrives after the page has gone (or for StrictMode's extra run)
    // is ignored.
    let ignore = false
    getGame(id)
      .then((game) => {
        if (!ignore) setState({ kind: 'loaded', game })
      })
      .catch((e: unknown) => {
        if (!ignore) setState(failedState(e))
      })
    return () => {
      ignore = true
    }
  }, [id])

  return (
    <section>
      <GameContent state={state} />
      <p>
        <Link to="/">Back to the start page</Link>
      </p>
    </section>
  )
}

function GameContent({ state }: { state: PageState }) {
  switch (state.kind) {
    case 'loading':
      return <p>Loading the game…</p>
    case 'notFound':
      return <h2>Game not found</h2>
    case 'failed':
      return <p role="alert">{state.message}</p>
    case 'loaded':
      return <LoadedGame initialGame={state.game} />
  }
}

/**
 * A loaded game that is being played. It owns the game from here on: each move goes to the server, and the board
 * then shows the game the server answers with. The other side's changes are pushed live (ADR 0016).
 */
function LoadedGame({ initialGame }: { initialGame: Game }) {
  const [game, setGame] = useState(initialGame)
  const [sending, setSending] = useState(false)
  const [error, setError] = useState<string | null>(null)
  // The ending being confirmed, such as "Resign this game?", or null while no question is open.
  const [confirming, setConfirming] = useState<EndAction | null>(null)

  /** Shows a game from the server, unless the one shown is newer; see applyUpdate for the rules. */
  function showGame(update: Game, source: UpdateSource) {
    // The function form of setGame gets the game as it is now, also when several updates arrive before React draws.
    setGame((shown) => applyUpdate(shown, update, source))
  }

  const { connection, presence } = useLiveGame({
    gameId: game.id,
    yourColor: game.yourColor,
    onPush: (pushed) => showGame(pushed, 'push'),
    onCatchUp: (loaded) => showGame(loaded, 'rest'),
  })

  /**
   * Sends a change of the game to the server and shows the game it answers with. While it runs, the board takes no
   * moves. If the server rejects it because its game differs from ours (409, 422), e.g. because the same game was
   * moved in another tab, the message is shown and the game is loaded again.
   */
  async function sendChange(request: () => Promise<Game>) {
    setSending(true)
    setError(null)
    try {
      showGame(await request(), 'rest')
    } catch (e) {
      setError(messageOf(e))
      if (e instanceof ApiError && (e.status === 409 || e.status === 422)) {
        await getGame(game.id).then(
          (loaded) => showGame(loaded, 'rest'),
          (reloadError: unknown) => setError(messageOf(reloadError)),
        )
      }
    } finally {
      setSending(false)
    }
  }

  function handleMove(move: string) {
    return sendChange(() => playMove(game.id, move))
  }

  function handleEnd(action: EndAction) {
    setConfirming(null)
    return sendChange(() => END_ACTIONS[action].send(game.id))
  }

  // The move to take back is named by its number, so a second click before the answer can't take back two moves.
  function handleUndo() {
    return sendChange(() => undoMove(game.id, pliesPlayed(game.fen)))
  }

  // A 409 here means someone else joined first: the message is shown and the reloaded game makes this a watcher.
  function handleJoin() {
    return sendChange(() => joinGame(game.id))
  }

  const viewer = viewerOf(game)
  const bottom = boardSide(viewer)
  const top = opponent(bottom)
  const captured = capturedPieces(game.fen)
  const inProgress = game.status === 'IN_PROGRESS'
  const shownPresence = presenceShown(viewer, game)
  const action = endAction(viewer, game)
  // A question only stays open while it still fits the game: if a push ends the game, or the friend joins while the
  // creator is asked whether to leave, the question goes away instead of sending a request the server would refuse.
  const asked = confirming === action ? action : null
  const offer = drawOfferView(viewer, game)

  // Each side's row next to its own side of the board, so they swap places when the board is turned.
  return (
    <>
      <GameStatus game={game} viewer={viewer} />
      {viewer.kind === 'player' && inProgress && <p>You play {colorName(viewer.color)}.</p>}
      {viewer.kind === 'player' && inProgress && game.waitingForOpponent && <WaitingForFriend game={game} />}
      {viewer.kind === 'canJoin' && (
        <p>
          <button type="button" onClick={handleJoin} disabled={sending}>
            Join game
          </button>
        </p>
      )}
      {connection === 'lost' && <p role="status">Connection lost, reconnecting…</p>}
      {error && <p role="alert">{error}</p>}
      <SideBar
        color={top}
        name={nameOf(game, top, 'top')}
        online={onlineOf(top, shownPresence, presence)}
        captures={captured[top]}
        lead={captured[top].points - captured[bottom].points}
        clock={<SideClock game={game} color={top} />}
      />
      <GameBoard
        game={game}
        onMove={handleMove}
        disabled={sending || !canMoveNow(viewer, game)}
        orientation={bottom}
      />
      <SideBar
        color={bottom}
        name={nameOf(game, bottom, 'bottom')}
        online={onlineOf(bottom, shownPresence, presence)}
        captures={captured[bottom]}
        lead={captured[bottom].points - captured[top].points}
        clock={<SideClock game={game} color={bottom} />}
      />
      {offer && (
        <DrawOffer
          view={offer}
          disabled={sending}
          onOffer={() => sendChange(() => offerDraw(game.id))}
          onCancel={() => sendChange(() => cancelDrawOffer(game.id))}
          onAccept={() => sendChange(() => acceptDraw(game.id))}
        />
      )}
      {canUndo(viewer, game) && (
        <p>
          <button type="button" onClick={handleUndo} disabled={sending}>
            Undo
          </button>
        </p>
      )}
      {/* Once the game has ended, "New game" next to the result takes this button's place. */}
      {action && (
        <p>
          <button type="button" onClick={() => setConfirming(action)} disabled={sending}>
            {END_ACTIONS[action].label}
          </button>
        </p>
      )}
      {asked && (
        <ConfirmDialog
          title={END_ACTIONS[asked].question}
          message={END_ACTIONS[asked].message}
          confirmLabel={END_ACTIONS[asked].label}
          onConfirm={() => handleEnd(asked)}
          onCancel={() => setConfirming(null)}
        />
      )}
    </>
  )
}

/**
 * Who plays this side, shown next to that side of the board, so the board always says who plays (ADR 0020). In a
 * friend game a player sees their opponent above the board and themselves below it, a watcher sees both; a free seat
 * has no name. A solo game's owner plays both sides, so its name appears once, below the board, and only to a watcher:
 * the owner knows the game is their own.
 */
function nameOf(game: Game, color: Color, row: 'top' | 'bottom'): string | undefined {
  if (game.mode === 'SOLO') {
    return row === 'bottom' && !game.youPlay ? (game.whitePlayer ?? undefined) : undefined
  }
  return (color === 'WHITE' ? game.whitePlayer : game.blackPlayer) ?? undefined
}

/**
 * Whether the player of this side has the game open, shown next to their side of the board if the viewer sees it (see
 * presenceShown). Undefined while the server hasn't said yet, or while the connection is lost.
 */
function onlineOf(color: Color, shown: Color[], presence: Presence | undefined): boolean | undefined {
  if (!presence || !shown.includes(color)) {
    return undefined
  }
  return color === 'WHITE' ? presence.whiteOnline : presence.blackOnline
}

/**
 * One side's clock in a game with a time limit, counting down while it runs (ADR 0018). A component of its own, so its
 * ticks, ten a second, draw only this clock again and not the whole page with the board. Once the game has ended, the
 * clock stays at the server's final value. Nothing in a game without a time limit.
 */
function SideClock({ game, color }: { game: Game; color: Color }) {
  const times = useCountdown(game)
  if (!times) {
    return null
  }
  return <Clock color={color} timeLeftMs={times[color]} running={game.runningClock === color} />
}

/** For the creator of a friend game while it waits for the friend: the link to send. */
function WaitingForFriend({ game }: { game: Game }) {
  // A game for a named opponent needs no link: they find it among their invites (ADR 0021). Only a game anyone may
  // join, which goes away with #237, is shared by its link.
  if (game.invitedUser !== null) {
    return null
  }
  // Built from the id rather than taken from the address bar, so nothing else in the current URL ends up in the link.
  const url = `${window.location.origin}/games/${encodeURIComponent(game.id)}`
  return <ShareLink url={url} />
}

/**
 * While the game goes on: whose turn it is, and whether that side is in check, or that a friend game still waits for
 * its second player. A player reads it as their own or their opponent's turn, a watcher sees that they only watch.
 * Once it has ended: the result, and "New game" of the same kind. The board is locked by then, since a finished game
 * has no legal moves.
 */
function GameStatus({ game, viewer }: { game: Game; viewer: Viewer }) {
  const username = useLogin().user?.username
  if (game.status === 'IN_PROGRESS' && game.waitingForOpponent) {
    return <p>{waitingText(game, viewer, username)}</p>
  }
  if (game.status === 'IN_PROGRESS') {
    return (
      <p>
        {turnText(game, viewer)}
        {game.check && <strong> · Check</strong>}
      </p>
    )
  }
  return (
    <div>
      <p role="status">
        <strong>{resultText(game.status, game.winner, viewer)}</strong>
      </p>
      <NextGameButton game={game} viewer={viewer} />
    </div>
  )
}

/**
 * Whom a friend game waits for. The invited user is told who invited them, everyone else whom it waits for. A game
 * without an invited user, which anyone may join, goes away with #237.
 */
function waitingText(game: Game, viewer: Viewer, username: string | undefined): string {
  if (game.invitedUser === null) {
    return viewer.kind === 'player' ? 'Waiting for your friend to join' : 'Waiting for a second player to join'
  }
  if (viewer.kind === 'canJoin' && game.invitedUser === username) {
    // A waiting game has exactly one player, its creator, in one of the two seats.
    return `${game.whitePlayer ?? game.blackPlayer} invited you`
  }
  return `Waiting for ${game.invitedUser} to join`
}

/**
 * The button after a game has ended: the same kind of game again, with the same time control. A player of a friend
 * game invites the same opponent again: "Rematch" after a game they played, "Invite again" when the invite was
 * declined or cancelled before anyone joined. Everyone else starts a new game of the same kind.
 */
function NextGameButton({ game, viewer }: { game: Game; viewer: Viewer }) {
  // null (no time limit) becomes no time control.
  const timeControl = game.timeControl ?? undefined
  const rematchWith = viewer.kind === 'player' ? opponentName(game, viewer.color) : null
  if (rematchWith === null) {
    return (
      <StartGameButton mode={game.mode} timeControl={timeControl}>
        New game
      </StartGameButton>
    )
  }
  return (
    <StartGameButton mode="FRIEND" timeControl={timeControl} opponent={rematchWith}>
      {game.waitingForOpponent ? 'Invite again' : 'Rematch'}
    </StartGameButton>
  )
}

/**
 * The opponent of the player of this color: whoever sits in the other seat, or the invited user if nobody took it.
 * Null for a game anyone could join that nobody joined.
 */
function opponentName(game: Game, color: Color): string | null {
  const otherSeat = color === 'WHITE' ? game.blackPlayer : game.whitePlayer
  return otherSeat ?? game.invitedUser
}

function turnText(game: Game, viewer: Viewer): string {
  switch (viewer.kind) {
    case 'player':
      return viewer.color === game.sideToMove ? 'Your turn' : "Opponent's turn"
    case 'watcher':
      return `Watching · ${colorName(game.sideToMove)} to move`
    case 'solo':
    case 'canJoin':
      return `${colorName(game.sideToMove)} to move`
  }
}

/** The ways a game can end: every status except IN_PROGRESS. */
type EndedStatus = Exclude<Status, 'IN_PROGRESS'>

/** How the game ended. A resignation is told from a player's own side: "You resigned." or "You win!". */
function resultText(status: EndedStatus, winner: Color | null, viewer: Viewer): string {
  switch (status) {
    case 'CHECKMATE':
      // The server stores a winner exactly for a checkmate, a resignation and a timeout (ADR 0017, ADR 0018), so a
      // missing one is our own mistake.
      if (!winner) throw new Error('A checkmate without a winner')
      return `Checkmate. ${colorName(winner)} wins.`
    case 'RESIGNED': {
      if (!winner) throw new Error('A resignation without a winner')
      const resigned = colorName(opponent(winner))
      if (viewer.kind !== 'player') {
        return `${resigned} resigned. ${colorName(winner)} wins.`
      }
      return viewer.color === winner ? `${resigned} resigned. You win!` : `You resigned. ${colorName(winner)} wins.`
    }
    case 'TIMEOUT': {
      if (!winner) throw new Error('A timeout without a winner')
      const ranOut = colorName(opponent(winner))
      if (viewer.kind !== 'player') {
        return `${ranOut} ran out of time. ${colorName(winner)} wins.`
      }
      return viewer.color === winner
        ? `${ranOut} ran out of time. You win!`
        : `You ran out of time. ${colorName(winner)} wins.`
    }
    case 'STALEMATE':
      return "Stalemate. It's a draw."
    case 'DRAW_AGREED':
      return 'Draw agreed.'
    case 'LEFT':
      return 'This game was left.'
    case 'DECLINED':
      return 'The invitation was declined.'
    default: {
      // Only compiles while every status above is handled: a new one in the API (via `npm run api:types`) makes the
      // build fail here, like a Java switch over an enum without a default.
      const unhandled: never = status
      throw new Error(`Unknown game status ${String(unhandled)}`)
    }
  }
}

function failedState(e: unknown): PageState {
  if (e instanceof ApiError && NOT_FOUND_STATUSES.includes(e.status)) {
    return { kind: 'notFound' }
  }
  return { kind: 'failed', message: messageOf(e) }
}

/** The text to show for an error: the server's own text for an API error, a general one for anything else. */
function messageOf(e: unknown): string {
  if (e instanceof ApiError) {
    return e.detail
  }
  // Not an API error, so a bug in our own code: keep the stack trace in the browser console.
  console.error(e)
  return 'Something went wrong. Please try again.'
}

export default GamePage
