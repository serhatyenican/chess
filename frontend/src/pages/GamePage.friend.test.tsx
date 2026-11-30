import { screen, waitFor } from '@testing-library/react'
import { afterEach, describe, expect, it, vi } from 'vitest'
import type { Game } from '../api/game'
import { getGame, startGame } from '../api/games'
import { FRIEND_GAME_WAITING, GAME_LEFT } from '../test/games'
import { renderAt } from '../test/renderAt'

// What the page shows for a friend game while it waits for the friend (#142). What someone else who opens the link
// sees, and playing the game, come with #143.

vi.mock('../api/games')

afterEach(() => {
  vi.resetAllMocks()
  vi.restoreAllMocks()
})

async function openGame(game: Game) {
  vi.mocked(getGame).mockResolvedValue(game)
  const rendered = renderAt(`/games/${game.id}`)
  await waitFor(() => expect(getGame).toHaveBeenCalled())
  return rendered
}

describe('a friend game waiting for the friend', () => {
  it('shows its creator their color and the link to send', async () => {
    await openGame(FRIEND_GAME_WAITING)

    expect(await screen.findByText('You play White.')).toBeInTheDocument()
    expect(screen.getByRole('textbox', { name: 'Send this link to your friend:' })).toHaveValue(
      `${window.location.origin}/games/${FRIEND_GAME_WAITING.id}`,
    )
    expect(screen.getByRole('button', { name: 'Copy' })).toBeInTheDocument()
    expect(screen.getByText('Reload this page once your friend has joined.')).toBeInTheDocument()
  })

  it('says that it waits instead of whose turn it is', async () => {
    await openGame(FRIEND_GAME_WAITING)

    expect(await screen.findByText('Waiting for your friend to join')).toBeInTheDocument()
    expect(screen.queryByText(/(White|Black) to move/)).not.toBeInTheDocument()
  })

  it('shows no link to anyone but its creator', async () => {
    await openGame({ ...FRIEND_GAME_WAITING, yourColor: null })

    expect(await screen.findByText('Waiting for a second player to join')).toBeInTheDocument()
    expect(screen.queryByRole('textbox')).not.toBeInTheDocument()
    expect(screen.queryByText(/You play/)).not.toBeInTheDocument()
  })

  it('shows no link once both players are in', async () => {
    await openGame({ ...FRIEND_GAME_WAITING, waitingForOpponent: false, legalMoves: ['e2e4'] })

    expect(await screen.findByText('White to move')).toBeInTheDocument()
    expect(screen.queryByRole('textbox')).not.toBeInTheDocument()
  })
})

describe('"New game" after a game has ended', () => {
  it.each([
    ['a friend game', 'FRIEND'],
    ['a solo game', 'SOLO'],
  ] as const)('starts another %s', async (_case, mode) => {
    const { user } = await openGame({ ...GAME_LEFT, mode })
    vi.mocked(startGame).mockReturnValue(new Promise(() => {}))

    await user.click(await screen.findByRole('button', { name: 'New game' }))

    expect(startGame).toHaveBeenCalledExactlyOnceWith(mode)
  })
})
