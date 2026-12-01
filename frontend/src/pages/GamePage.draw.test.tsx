import { screen } from '@testing-library/react'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { ApiError } from '../api/ApiError'
import type { Game } from '../api/game'
import { acceptDraw, cancelDrawOffer, getGame, offerDraw, playMove } from '../api/games'
import { square } from '../test/board'
import { FRIEND_GAME_WAITING, NEW_GAME } from '../test/games'
import { liveGame } from '../test/liveGame'
import { openGame } from '../test/openGame'

// Draw offers on the game page (#166, ADR 0017): what each player and a watcher see, and what each button sends.
// The offer line is found by its text, not by role="status": the page has other status regions, such as dnd-kit's.

vi.mock('../api/games')

afterEach(() => {
  vi.resetAllMocks()
})

/** A friend game with both players, as White sees it: White to move, no offer open. */
const FULL_AS_WHITE: Game = {
  ...FRIEND_GAME_WAITING,
  version: 1,
  waitingForOpponent: false,
  legalMoves: ['e2e4', 'g1f3'],
}

/** The same game with White's open offer. */
const WHITE_OFFERS: Game = { ...FULL_AS_WHITE, version: 2, drawOfferedBy: 'WHITE' }

/** The same game with Black's open offer. */
const BLACK_OFFERS: Game = { ...FULL_AS_WHITE, version: 2, drawOfferedBy: 'BLACK' }

const AGREED: Game = { ...FULL_AS_WHITE, version: 3, status: 'DRAW_AGREED', legalMoves: [] }

function button(name: string) {
  return screen.queryByRole('button', { name })
}

describe('a player without an open offer', () => {
  it('can offer a draw', async () => {
    const { user } = await openGame(FULL_AS_WHITE)
    vi.mocked(offerDraw).mockResolvedValue(WHITE_OFFERS)

    await user.click(button('Offer draw')!)

    expect(offerDraw).toHaveBeenCalledExactlyOnceWith(FULL_AS_WHITE.id)
    expect(await screen.findByText('You offered a draw.')).toBeInTheDocument()
    expect(button('Offer draw')).not.toBeInTheDocument()
  })

  it('sees "Offer draw" next to "Resign", and no offer', async () => {
    await openGame(FULL_AS_WHITE)

    expect(button('Offer draw')).toBeEnabled()
    expect(button('Resign')).toBeEnabled()
    expect(screen.queryByText(/offer(s|ed) a draw/)).not.toBeInTheDocument()
  })
})

describe('a player with their own open offer', () => {
  it('can withdraw it', async () => {
    const { user } = await openGame(WHITE_OFFERS)
    vi.mocked(cancelDrawOffer).mockResolvedValue({ ...FULL_AS_WHITE, version: 3 })

    expect(screen.getByText('You offered a draw.')).toBeInTheDocument()
    await user.click(button('Withdraw')!)

    expect(cancelDrawOffer).toHaveBeenCalledExactlyOnceWith(FULL_AS_WHITE.id)
    expect(await screen.findByRole('button', { name: 'Offer draw' })).toBeEnabled()
    expect(screen.queryByText('You offered a draw.')).not.toBeInTheDocument()
  })

  it('keeps it after their own move, and loses it when the opponent moves', async () => {
    const { user } = await openGame(WHITE_OFFERS)
    vi.mocked(playMove).mockResolvedValue({
      ...WHITE_OFFERS,
      version: 3,
      fen: 'rnbqkbnr/pppppppp/8/8/4P3/8/PPPP1PPP/RNBQKBNR b KQkq - 0 1',
      sideToMove: 'BLACK',
    })

    await user.click(square('e2'))
    await user.click(square('e4'))

    expect(await screen.findByText("Opponent's turn")).toBeInTheDocument()
    expect(screen.getByText('You offered a draw.')).toBeInTheDocument()

    // Black answers by moving: the server clears the offer.
    liveGame.push({
      ...FULL_AS_WHITE,
      version: 4,
      fen: 'rnbqkbnr/pppp1ppp/8/4p3/4P3/8/PPPP1PPP/RNBQKBNR w KQkq - 0 2',
      yourColor: null,
    })

    expect(await screen.findByText('Your turn')).toBeInTheDocument()
    expect(screen.queryByText('You offered a draw.')).not.toBeInTheDocument()
    expect(button('Offer draw')).toBeEnabled()
  })
})

describe('a player with the opponent\'s open offer', () => {
  it('sees who offers, with Accept and Decline, and no Offer button', async () => {
    await openGame(BLACK_OFFERS)

    expect(screen.getByText('Black offers a draw.')).toBeInTheDocument()
    expect(button('Accept')).toBeEnabled()
    expect(button('Decline')).toBeEnabled()
    expect(button('Offer draw')).not.toBeInTheDocument()
  })

  it('ends the game in a draw on Accept', async () => {
    const { user } = await openGame(BLACK_OFFERS)
    vi.mocked(acceptDraw).mockResolvedValue(AGREED)

    await user.click(button('Accept')!)

    expect(acceptDraw).toHaveBeenCalledExactlyOnceWith(FULL_AS_WHITE.id)
    expect(await screen.findByText('Draw agreed.')).toBeInTheDocument()
    expect(button('Accept')).not.toBeInTheDocument()
    expect(button('Resign')).not.toBeInTheDocument()
  })

  it('removes the offer on Decline', async () => {
    const { user } = await openGame(BLACK_OFFERS)
    vi.mocked(cancelDrawOffer).mockResolvedValue({ ...FULL_AS_WHITE, version: 3 })

    await user.click(button('Decline')!)

    expect(cancelDrawOffer).toHaveBeenCalledExactlyOnceWith(FULL_AS_WHITE.id)
    expect(await screen.findByRole('button', { name: 'Offer draw' })).toBeEnabled()
    expect(screen.queryByText('Black offers a draw.')).not.toBeInTheDocument()
  })

  it('sees an offer the moment it is pushed', async () => {
    await openGame(FULL_AS_WHITE)

    liveGame.push({ ...BLACK_OFFERS, yourColor: null })

    expect(await screen.findByText('Black offers a draw.')).toBeInTheDocument()
    expect(button('Accept')).toBeEnabled()
  })

  it('shows the message of a 409 and the server\'s game, when the offer was withdrawn meanwhile', async () => {
    const { user } = await openGame(BLACK_OFFERS)
    vi.mocked(acceptDraw).mockRejectedValue(
      new ApiError(409, 'Draw offer', `Game ${FULL_AS_WHITE.id} has no open draw offer`),
    )
    vi.mocked(getGame).mockResolvedValue({ ...FULL_AS_WHITE, version: 3 })

    await user.click(button('Accept')!)

    expect(await screen.findByRole('alert')).toHaveTextContent('has no open draw offer')
    expect(await screen.findByRole('button', { name: 'Offer draw' })).toBeEnabled()
    expect(screen.queryByText('Black offers a draw.')).not.toBeInTheDocument()
  })

  it('disables the buttons while the answer is being sent', async () => {
    const { user } = await openGame(BLACK_OFFERS)
    vi.mocked(acceptDraw).mockReturnValue(new Promise(() => {}))

    await user.click(button('Accept')!)

    expect(button('Accept')).toBeDisabled()
    expect(button('Decline')).toBeDisabled()
  })
})

describe('a watcher', () => {
  it('sees an offer, without buttons', async () => {
    await openGame({ ...WHITE_OFFERS, yourColor: null })

    expect(screen.getByText('White offers a draw.')).toBeInTheDocument()
    expect(button('Accept')).not.toBeInTheDocument()
    expect(button('Decline')).not.toBeInTheDocument()
    expect(button('Withdraw')).not.toBeInTheDocument()
    expect(button('Offer draw')).not.toBeInTheDocument()
  })

  it('sees the agreed draw when it is pushed', async () => {
    await openGame({ ...WHITE_OFFERS, yourColor: null })

    liveGame.push({ ...AGREED, yourColor: null })

    expect(await screen.findByText('Draw agreed.')).toBeInTheDocument()
    expect(screen.queryByText('White offers a draw.')).not.toBeInTheDocument()
  })
})

describe('no draw offers', () => {
  it.each([
    ['in a solo game', NEW_GAME],
    ['while the game waits for the friend', FRIEND_GAME_WAITING],
    ['once the game has ended', AGREED],
  ])('%s', async (_case, game) => {
    await openGame(game)

    expect(button('Offer draw')).not.toBeInTheDocument()
  })
})
