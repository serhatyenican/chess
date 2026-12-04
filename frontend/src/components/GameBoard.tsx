import { type CSSProperties, useState } from 'react'
import { Chessboard, type PieceDataType } from 'react-chessboard'
import type { Color, Game } from '../api/game'
import { pieceLetter } from '../chess/colors'
import { kingSquare } from '../chess/kingSquare'
import { findMove, hasMoves, moveSquares, promotionsFor, targetsFrom } from '../chess/moves'
import {
  BOARD_STYLE,
  CHECK_STYLE,
  DARK_SQUARE_STYLE,
  LAST_MOVE_STYLE,
  LIGHT_SQUARE_STYLE,
  SELECTED_STYLE,
  TARGET_STYLE,
} from './boardStyles'
import PromotionPicker from './PromotionPicker'

type GameBoardProps = {
  game: Game
  /** Called with a legal move in UCI notation, such as "e2e4". The board doesn't move the piece itself. */
  onMove: (move: string) => void
  /** True while the board takes no moves: while one is being sent, or when it isn't the viewer's turn. */
  disabled: boolean
  /** The side at the bottom of the board: a player's own color, White in a solo game or for the invited user. */
  orientation: Color
}

/**
 * Draws the game's position, with the given side at the bottom. A move is made by
 * dragging a piece, or by clicking it and then a target square; a pawn reaching the last rank first asks for the
 * piece. The board only reports the move: the page sends it, and the board then shows the position the server
 * answers with (ADR 0006).
 */
function GameBoard({ game, onMove, disabled, orientation }: GameBoardProps) {
  // The square of the selected piece. Only the board cares about it, so it is the board's own state.
  const [selected, setSelected] = useState<string | null>(null)
  // A pawn move to the last rank that waits for the piece, chosen in the promotion picker.
  const [promotion, setPromotion] = useState<{ from: string; to: string } | null>(null)

  const playable = !disabled && game.status === 'IN_PROGRESS'
  // react-chessboard names pieces like "wP" or "bK": the first letter is the color.
  const sideToMove = pieceLetter(game.sideToMove)
  const isOwnPiece = (piece: PieceDataType | null) => piece?.pieceType.startsWith(sideToMove) ?? false
  // Only a piece of the side to move that has a legal move can be picked up: a blocked or pinned piece can't, and in
  // check only the pieces that can get out of it light up.
  const canMove = (piece: PieceDataType | null, square: string | null) =>
    square !== null && isOwnPiece(piece) && hasMoves(game.legalMoves, square)

  function play(from: string, to: string) {
    setSelected(null)
    const move = findMove(game.legalMoves, from, to)
    if (move) {
      onMove(move)
    } else if (promotionsFor(game.legalMoves, from, to).length > 0) {
      setPromotion({ from, to })
    }
  }

  function handleSquareClick({ piece, square }: { piece: PieceDataType | null; square: string }) {
    if (!playable) {
      return
    }
    if (selected && targetsFrom(game.legalMoves, selected).includes(square)) {
      play(selected, square)
    } else if (canMove(piece, square) && square !== selected) {
      setSelected(square)
    } else {
      setSelected(null)
    }
  }

  return (
    // The board fills the width of its container: the page's board column limits its size.
    <div>
      <Chessboard
        options={{
          id: 'game',
          position: game.fen,
          boardOrientation: orientation === 'WHITE' ? 'white' : 'black',
          boardStyle: BOARD_STYLE,
          lightSquareStyle: LIGHT_SQUARE_STYLE,
          darkSquareStyle: DARK_SQUARE_STYLE,
          squareStyles: squareStyles(game, selected),
          canDragPiece: ({ piece, square }) => playable && canMove(piece, square),
          onPieceDrop: ({ sourceSquare, targetSquare }) => {
            if (targetSquare) {
              play(sourceSquare, targetSquare)
            }
            // Always false, so the piece goes back: the board shows the server's position once it answers.
            return false
          },
          onSquareClick: handleSquareClick,
        }}
      />
      {promotion && (
        <PromotionPicker
          color={game.sideToMove}
          pieces={promotionsFor(game.legalMoves, promotion.from, promotion.to)}
          onChoose={(piece) => {
            setPromotion(null)
            onMove(promotion.from + promotion.to + piece)
          }}
          onCancel={() => setPromotion(null)}
        />
      )}
    </div>
  )
}

/**
 * The marks on the board: the move played last, the king in check, the selected piece, and the squares it can move to.
 * The selected piece's mark replaces the last move's; a target's dot is drawn on top of it, so both stay visible.
 */
function squareStyles(game: Game, selected: string | null): Record<string, CSSProperties> {
  const styles: Record<string, CSSProperties> = {}
  if (game.lastMove) {
    moveSquares(game.lastMove).forEach((square) => {
      styles[square] = LAST_MOVE_STYLE
    })
  }
  // Never on a square of the last move: that move ended on the checking piece's square, not the king's.
  if (game.check) {
    styles[kingSquare(game.fen, game.sideToMove)] = CHECK_STYLE
  }
  if (selected) {
    styles[selected] = SELECTED_STYLE
    targetsFrom(game.legalMoves, selected).forEach((target) => {
      styles[target] = styles[target] === LAST_MOVE_STYLE ? onLastMove(TARGET_STYLE) : TARGET_STYLE
    })
  }
  return styles
}

/** A mark drawn on top of the last move's background, as two CSS background layers. */
function onLastMove(style: CSSProperties): CSSProperties {
  return { background: `${String(style.background)}, ${String(LAST_MOVE_STYLE.background)}` }
}

export default GameBoard
