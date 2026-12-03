import { screen, waitFor, within } from '@testing-library/react'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { ApiError } from '../api/ApiError'
import type { Invite } from '../api/game'
import { declineGame, getGame, joinGame, listGames, listInvites, listOpponents } from '../api/games'
import { FRIEND_GAME_WAITING, NO_GAMES } from '../test/games'
import { renderAt } from '../test/renderAt'

// The invites on the start page (#228, ADR 0021): what the user can do with them, and what that sends.

vi.mock('../api/games')

const FROM_ANNA: Invite = {
  gameId: FRIEND_GAME_WAITING.id,
  invitedBy: 'anna',
  timeControl: { minutes: 5, incrementSeconds: 0 },
  invitedAt: '2026-12-01T12:00:00Z',
}

beforeEach(() => {
  vi.mocked(listGames).mockResolvedValue(NO_GAMES)
  vi.mocked(listOpponents).mockResolvedValue([])
  vi.mocked(listInvites).mockResolvedValue([FROM_ANNA])
  // The game page loads the game after the navigation; it stays loading, since these tests are about the list.
  vi.mocked(getGame).mockReturnValue(new Promise(() => {}))
})

afterEach(() => {
  vi.resetAllMocks()
  vi.restoreAllMocks()
})

/** The invites list, once it has loaded. */
async function invites() {
  return screen.findByRole('region', { name: 'Invites' })
}

describe('InvitesList', () => {
  it('lists who invited me', async () => {
    renderAt('/')

    expect(within(await invites()).getByText(/anna invited you/)).toBeInTheDocument()
  })

  it('joins an invite and opens its game', async () => {
    vi.mocked(joinGame).mockResolvedValue({ ...FRIEND_GAME_WAITING, yourColor: 'BLACK', waitingForOpponent: false })
    const { user } = renderAt('/')

    await user.click(within(await invites()).getByRole('button', { name: /^Join/ }))

    expect(joinGame).toHaveBeenCalledExactlyOnceWith(FROM_ANNA.gameId)
    await waitFor(() => expect(getGame).toHaveBeenCalledWith(FROM_ANNA.gameId))
  })

  it('declines an invite and takes it off the list', async () => {
    vi.mocked(declineGame).mockResolvedValue({ ...FRIEND_GAME_WAITING, status: 'DECLINED' })
    const { user } = renderAt('/')

    await user.click(within(await invites()).getByRole('button', { name: /^Decline/ }))

    expect(declineGame).toHaveBeenCalledExactlyOnceWith(FROM_ANNA.gameId)
    await waitFor(() => expect(screen.queryByText(/anna invited you/)).not.toBeInTheDocument())
  })

  it('shows why an invite could not be declined, and keeps it', async () => {
    vi.mocked(declineGame).mockRejectedValue(
      new ApiError(409, 'Game over', `Game ${FROM_ANNA.gameId} has already ended: LEFT`),
    )
    const { user } = renderAt('/')

    await user.click(within(await invites()).getByRole('button', { name: /^Decline/ }))

    expect(await within(await invites()).findByRole('alert')).toHaveTextContent('has already ended: LEFT')
    expect(screen.getByText(/anna invited you/)).toBeInTheDocument()
  })

  it('is not shown without invites', async () => {
    vi.mocked(listInvites).mockResolvedValue([])
    renderAt('/')

    await screen.findByText('No games yet')
    expect(screen.queryByRole('heading', { name: 'Invites' })).not.toBeInTheDocument()
  })
})
