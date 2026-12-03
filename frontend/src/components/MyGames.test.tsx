import { screen, waitFor, within } from '@testing-library/react'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { ApiError } from '../api/ApiError'
import type { GameSummary } from '../api/game'
import { getGame, listGames, listInvites, listOpponents } from '../api/games'
import { NO_GAMES } from '../test/games'
import { renderAt } from '../test/renderAt'

vi.mock('../api/games')

/** A friend game against alice, in progress. */
const AGAINST_ALICE: GameSummary = {
  id: '5b0e6f1c-2f43-4d8e-9a57-0c7c9b3a4d11',
  mode: 'FRIEND',
  opponent: 'alice',
  invitedUser: 'alice',
  yourColor: 'WHITE',
  timeControl: { minutes: 5, incrementSeconds: 0 },
  status: 'IN_PROGRESS',
  winner: null,
  updatedAt: '2026-12-01T12:00:00Z',
}

/** A friend game that still waits for its second player. */
const WAITING: GameSummary = {
  ...AGAINST_ALICE,
  id: '0d7a4c55-6c11-4a0b-8f1e-3b2d9e8f7a22',
  opponent: null,
  invitedUser: 'bob',
  timeControl: null,
}

/** A solo game that was left. */
const SOLO_LEFT: GameSummary = {
  ...AGAINST_ALICE,
  id: 'c3f1e2d4-8b7a-4c6d-9e5f-1a2b3c4d5e33',
  mode: 'SOLO',
  opponent: null,
  invitedUser: null,
  yourColor: null,
  timeControl: null,
  status: 'LEFT',
  updatedAt: '2026-11-30T12:00:00Z',
}

beforeEach(() => {
  // Today is fixed, since a line shows the year of a game from another year. Only Date is faked: user clicks still need
  // real timers.
  vi.useFakeTimers({ toFake: ['Date'] })
  vi.setSystemTime(new Date('2026-12-01T18:00:00Z'))
  // The start page also loads the recent opponents for the invite form.
  vi.mocked(listOpponents).mockResolvedValue([])
  vi.mocked(listInvites).mockResolvedValue([])
  // Opening a game leads to its page, which then stays loading: these tests are about the list.
  vi.mocked(getGame).mockReturnValue(new Promise(() => {}))
})

afterEach(() => {
  vi.useRealTimers()
  vi.resetAllMocks()
  vi.restoreAllMocks()
})

/** Returns the lines of the list, once it has loaded. */
async function gameLines() {
  const list = await screen.findByRole('list')
  return within(list).getAllByRole('listitem').map((line) => line.textContent)
}

describe('MyGames', () => {
  it('lists my games in the order the server sends them', async () => {
    vi.mocked(listGames).mockResolvedValue({ games: [AGAINST_ALICE, WAITING, SOLO_LEFT], hasMore: false })
    renderAt('/')

    expect(screen.getByRole('heading', { name: 'My games' })).toBeInTheDocument()
    expect(await gameLines()).toEqual([
      'vs alice · 5 + 0 · In progress · 1 Dec',
      'Waiting for bob · In progress · 1 Dec',
      'Solo · Left · 30 Nov',
    ])
    expect(listGames).toHaveBeenCalledOnce()
  })

  it('opens a game when its line is clicked', async () => {
    vi.mocked(listGames).mockResolvedValue({ games: [AGAINST_ALICE, SOLO_LEFT], hasMore: false })
    const { user } = renderAt('/')

    await user.click(await screen.findByRole('link', { name: 'Solo · Left · 30 Nov' }))

    await waitFor(() => expect(getGame).toHaveBeenCalledWith(SOLO_LEFT.id))
  })

  it('links each line to its game, so it can also be opened in a new tab', async () => {
    vi.mocked(listGames).mockResolvedValue({ games: [AGAINST_ALICE], hasMore: false })
    renderAt('/')

    expect(await screen.findByRole('link', { name: 'vs alice · 5 + 0 · In progress · 1 Dec' }))
      .toHaveAttribute('href', `/games/${AGAINST_ALICE.id}`)
  })

  it('shows the ongoing games in bold', async () => {
    vi.mocked(listGames).mockResolvedValue({ games: [AGAINST_ALICE, SOLO_LEFT], hasMore: false })
    renderAt('/')

    const ongoing = await screen.findByRole('link', { name: 'vs alice · 5 + 0 · In progress · 1 Dec' })
    const ended = screen.getByRole('link', { name: 'Solo · Left · 30 Nov' })
    expect(ongoing.querySelector('strong')).toHaveTextContent('vs alice · 5 + 0 · In progress · 1 Dec')
    expect(ended.querySelector('strong')).toBeNull()
  })

  it('says so when I have no games yet', async () => {
    vi.mocked(listGames).mockResolvedValue(NO_GAMES)
    renderAt('/')

    expect(await screen.findByText('No games yet')).toBeInTheDocument()
    expect(screen.queryByRole('list')).not.toBeInTheDocument()
  })

  it('shows that the games are loading', () => {
    vi.mocked(listGames).mockReturnValue(new Promise(() => {}))
    renderAt('/')

    expect(screen.getByText('Loading your games…')).toBeInTheDocument()
  })

  it('shows why the games could not be loaded', async () => {
    vi.mocked(listGames).mockRejectedValue(ApiError.network(new TypeError('Failed to fetch')))
    renderAt('/')

    expect(await screen.findByRole('alert')).toHaveTextContent('Could not reach the server. Check that it is running.')
  })

  it('shows a general message for an unexpected error, and logs it', async () => {
    const bug = new Error('boom')
    vi.mocked(listGames).mockRejectedValue(bug)
    const consoleError = vi.spyOn(console, 'error').mockImplementation(() => {})
    renderAt('/')

    expect(await screen.findByRole('alert')).toHaveTextContent('Could not load your games.')
    expect(consoleError).toHaveBeenCalledWith(bug)
  })
})
