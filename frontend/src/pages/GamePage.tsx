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
import { positionAfter } from '../chess/history'
import { pliesPlayed } from '../chess/moves'
import Clock from '../components/Clock'
import ConfirmDialog from '../components/ConfirmDialog'
import DrawOffer from '../components/DrawOffer'
import GameBoard from '../components/GameBoard'
import MoveList from '../components/MoveList'
import SideBar from '../components/SideBar'
import StartGameButton from '../components/StartGameButton'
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
import styles from './GamePage.module.css'

/**
 * What the page shows. One type with a case per situation, so impossible mixes such as "loading, but with an error"
 * can't happen. TypeScript only lets the code read `game` after checking that `kind` is 'loaded'.
 */
type PageState =
  | { kind: 'loading' }
  | { kind: 'loaded'; game: Game }
  | { kind: 'notFound' }
  | { kind: 'notYours' }
  | { kind: 'failed'; message: string }

/**
 * Both mean that there is no game behind the link: 404 for an unknown id, 400 for one that isn't a UUID at all (a
 * typo, or a link cut off when copied). Loading a game sends nothing but the id, so a 400 can't mean anything else.
 */
const NOT_FOUND_STATUSES: (number | null)[] = [400, 404]

/**
 * The game is someone else's: only its players and its invited user may see it (ADR 0021). Loading a game sends nothing
 * but the id, so a 403 can't mean anything else.
 */
const NOT_YOURS_STATUS = 403

/**
 * What each way to end a game early looks like and sends: its button, the question that confirms it, and its request.
 * A `Record` over `EndAction` must have an entry for each, like an `EnumMap` that the compiler checks is complete.
 */
const END_ACTIONS: Record<
  EndAction,
  { label: string; question: string; message: string; keepLabel?: string; send: (id: string) => Promise<Game> }
> = {
  leave: {
    label: 'Leave game',
    question: 'Leave this game?',
    message: "The game ends here and can't be continued. Its link still shows the final position.",
    send: leaveGame,
  },
  cancel: {
    label: 'Cancel invite',
    question: 'Cancel the invite?',
    message: "The game ends before it started, and the invited user can't join it any more.",
    // "Cancel" next to "Cancel invite" would read as either.
    keepLabel: 'Keep the invite',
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
    case 'notYours':
      return (
        <>
          <h2>This game isn't yours</h2>
          <p>Only its players and the invited user can open it.</p>
        </>
      )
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
  // The ply whose position the board shows while looking back at an earlier move (#235), or null while it follows the
  // game. A pushed game doesn't change it, so a new move doesn't make the view jump.
  const [viewedPly, setViewedPly] = useState<number | null>(null)
  // A move taken back while looking at it, or before it, leaves nothing to look back at: the board follows the game
  // again. Clearing it, not just ignoring it, keeps it from coming back once more moves are played. Setting state
  // while rendering is React's way to adjust state to new data: it draws again at once, before anything is shown.
  if (viewedPly !== null && viewedPly >= game.moves.length) {
    setViewedPly(null)
  }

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

  // Only the invited user can join (ADR 0021). A 409 here means the same user joined in another tab first: the message
  // is shown and the reloaded game makes them a player.
  function handleJoin() {
    return sendChange(() => joinGame(game.id))
  }

  const viewer = viewerOf(game)
  const bottom = boardSide(viewer)
  const top = opponent(bottom)
  const lookingBack = viewedPly !== null
  // The board and the captured pieces show the position looked at; everything else stays with the game itself.
  const shown = lookingBack ? positionAfter(game, viewedPly) : game
  const captured = capturedPieces(shown.fen)
  const inProgress = game.status === 'IN_PROGRESS'
  const shownPresence = presenceShown(viewer, game)
  const action = endAction(viewer, game)
  // A question only stays open while it still fits the game: if a push ends the game, or the friend joins while the
  // creator is asked whether to leave, the question goes away instead of sending a request the server would refuse.
  const asked = confirming === action ? action : null
  const offer = drawOfferView(viewer, game)
  const youPlay = viewer.kind === 'player' && inProgress ? viewer.color : null
  const undo = canUndo(viewer, game)
  const buttons = offer?.kind === 'noOffer' || undo || action !== null

  // The board column: the status banner, then each side's bar next to its own side of the board, so the bars swap
  // places when the board is turned. The side panel stands to its right, or below it on a narrow screen.
  return (
    <>
      <div className={styles.layout}>
        <div className={styles.boardColumn}>
          <GameStatus game={game} viewer={viewer} onJoin={handleJoin} sending={sending} />
          {connection === 'lost' && (
            <p role="status" className={`${styles.notice} ${styles.connection}`}>
              Connection lost, reconnecting…
            </p>
          )}
          {error && (
            <p role="alert" className={styles.notice}>
              {error}
            </p>
          )}
          <SideBar
            color={top}
            name={nameOf(game, top)}
            online={onlineOf(top, shownPresence, presence)}
            captures={captured[top]}
            lead={captured[top].points - captured[bottom].points}
            clock={<SideClock game={game} color={top} />}
          />
          <GameBoard
            game={shown}
            onMove={handleMove}
            disabled={sending || lookingBack || !canMoveNow(viewer, game)}
            orientation={bottom}
          />
          <SideBar
            color={bottom}
            name={nameOf(game, bottom)}
            online={onlineOf(bottom, shownPresence, presence)}
            captures={captured[bottom]}
            lead={captured[bottom].points - captured[top].points}
            clock={<SideClock game={game} color={bottom} />}
          />
        </div>
        {/* The side panel: the moves, then what the user can do. */}
        <div className={`card ${styles.panel}`}>
          <MoveList moves={game.moves} viewedPly={viewedPly} onView={setViewedPly} />
          {(youPlay || offer || buttons) && (
            <div className={styles.actions}>
              {youPlay && <p className={styles.youPlay}>You play {colorName(youPlay)}.</p>}
              {offer && (
                <DrawOffer
                  view={offer}
                  disabled={sending}
                  onCancel={() => sendChange(() => cancelDrawOffer(game.id))}
                  onAccept={() => sendChange(() => acceptDraw(game.id))}
                />
              )}
              {/* One row that wraps, the button that ends the game last. Once the game has ended, "New game" in the
                  banner takes the place of these. */}
              {buttons && (
                <p className={styles.buttons}>
                  {offer?.kind === 'noOffer' && (
                    <button type="button" onClick={() => sendChange(() => offerDraw(game.id))} disabled={sending}>
                      Offer draw
                    </button>
                  )}
                  {undo && (
                    <button type="button" onClick={handleUndo} disabled={sending}>
                      Undo
                    </button>
                  )}
                  {action && (
                    <button type="button" className="danger" onClick={() => setConfirming(action)} disabled={sending}>
                      {END_ACTIONS[action].label}
                    </button>
                  )}
                </p>
              )}
            </div>
          )}
        </div>
      </div>
      {asked && (
        <ConfirmDialog
          title={END_ACTIONS[asked].question}
          message={END_ACTIONS[asked].message}
          confirmLabel={END_ACTIONS[asked].label}
          cancelLabel={END_ACTIONS[asked].keepLabel}
          onConfirm={() => handleEnd(asked)}
          onCancel={() => setConfirming(null)}
        />
      )}
    </>
  )
}

/**
 * Who plays this side, shown next to that side of the board, so the board always says who plays (ADR 0020). In a
 * friend game a player sees their opponent above the board and themselves below it; a free seat has no name. A solo
 * game shows no names: only its owner sees it (ADR 0021), and they know the game is their own.
 */
function nameOf(game: Game, color: Color): string | undefined {
  if (game.mode === 'SOLO') {
    return undefined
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

type GameStatusProps = {
  game: Game
  viewer: Viewer
  /** Joins the game: the invited user's "Join game" button. */
  onJoin: () => void
  /** Whether a change is on its way to the server, so the button waits. */
  sending: boolean
}

/**
 * While the game goes on: whose turn it is, and whether that side is in check, or that a friend game still waits for
 * its invited user. A player reads it as their own or their opponent's turn. Once it has ended: the result, and the
 * button for the next game. The board is locked by then, since a finished game has no legal moves.
 * <p>
 * The banner holds the next step where there is one, on a wide and a narrow screen alike: "Join game" for the invited
 * user, "New game" or "Rematch" after the end.
 */
function GameStatus({ game, viewer, onJoin, sending }: GameStatusProps) {
  if (game.status === 'IN_PROGRESS' && game.waitingForOpponent) {
    return (
      <div className={styles.banner}>
        <p>{waitingText(game, viewer)}</p>
        {viewer.kind === 'invited' && (
          <button type="button" className="primary" onClick={onJoin} disabled={sending}>
            Join game
          </button>
        )}
      </div>
    )
  }
  if (game.status === 'IN_PROGRESS') {
    // Only a player of a friend game has turns of their own: the owner of a solo game always moves.
    const yourTurn = viewer.kind === 'player' && viewer.color === game.sideToMove
    return (
      <div className={yourTurn ? `${styles.banner} ${styles.yourTurn}` : styles.banner}>
        <p>
          {turnText(game, viewer)}
          {game.check && <span className={styles.check}> · Check</span>}
        </p>
      </div>
    )
  }
  return (
    <div className={`${styles.banner} ${styles.result}`}>
      <p role="status">{resultText(game.status, game.winner, viewer)}</p>
      {/* A div, not a paragraph: the button shows its error in a <p> of its own, and a <p> can't contain another. */}
      <div>
        <NextGameButton game={game} viewer={viewer} />
      </div>
    </div>
  )
}

/**
 * Whom a friend game waits for: the invited user is told who invited them, the creator whom it waits for (ADR 0021).
 */
function waitingText(game: Game, viewer: Viewer): string {
  if (viewer.kind === 'invited') {
    // A waiting game has exactly one player, its creator, in one of the two seats.
    return `${game.whitePlayer ?? game.blackPlayer} invited you`
  }
  return `Waiting for ${game.invitedUser} to join`
}

/**
 * The button after a game has ended. The owner of a solo game starts another one. A player of a friend game invites
 * the same opponent again, with the same time control: "Rematch" after a game they played, "Invite again" when the
 * invite was declined or cancelled before anyone joined. The invited user who never joined gets none: the game wasn't
 * theirs to start, and the start page is a link away.
 */
function NextGameButton({ game, viewer }: { game: Game; viewer: Viewer }) {
  switch (viewer.kind) {
    case 'solo':
      return <StartGameButton mode="SOLO">New game</StartGameButton>
    case 'player':
      return (
        // null (no time limit) becomes no time control.
        <StartGameButton
          mode="FRIEND"
          timeControl={game.timeControl ?? undefined}
          opponent={opponentName(game, viewer.color)}
        >
          {game.waitingForOpponent ? 'Invite again' : 'Rematch'}
        </StartGameButton>
      )
    case 'invited':
      return null
  }
}

/** The opponent of the player of this color: whoever sits in the other seat, or the invited user if nobody took it. */
function opponentName(game: Game, color: Color): string | undefined {
  const otherSeat = color === 'WHITE' ? game.blackPlayer : game.whitePlayer
  return otherSeat ?? game.invitedUser ?? undefined
}

function turnText(game: Game, viewer: Viewer): string {
  switch (viewer.kind) {
    case 'player':
      return viewer.color === game.sideToMove ? 'Your turn' : "Opponent's turn"
    case 'solo':
    case 'invited':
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
      // A friend game can only be left while it waits for its opponent (ADR 0017): that cancels the invite.
      return viewer.kind === 'solo' ? 'This game was left.' : 'The invitation was cancelled.'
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
  if (e instanceof ApiError && e.status === NOT_YOURS_STATUS) {
    return { kind: 'notYours' }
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
