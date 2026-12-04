import { screen } from '@testing-library/react'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { getGame, listGames, listInvites, listOpponents } from './api/games'
import { NEW_GAME, NO_GAMES } from './test/games'
import { renderAt, TEST_USER } from './test/renderAt'

vi.mock('./api/games')

beforeEach(() => {
  vi.mocked(listGames).mockResolvedValue(NO_GAMES)
  vi.mocked(listOpponents).mockResolvedValue([])
  vi.mocked(listInvites).mockResolvedValue([])
})

describe('App', () => {
  it('shows the heading on every page', () => {
    renderAt('/')

    expect(screen.getByRole('heading', { level: 1, name: 'Chess' })).toBeInTheDocument()
  })

  it('shows who is logged in in the top bar, whose app name leads to the start page', async () => {
    vi.mocked(getGame).mockResolvedValue(NEW_GAME)
    const { user } = renderAt(`/games/${NEW_GAME.id}`)
    await screen.findByText('White to move')

    expect(screen.getByText(TEST_USER.username)).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Log out' })).toBeInTheDocument()

    await user.click(screen.getByRole('link', { name: 'Chess' }))

    expect(screen.getByRole('button', { name: 'Play solo' })).toBeInTheDocument()
  })

  it('opens the start page at /', () => {
    renderAt('/')

    expect(screen.getByRole('button', { name: 'Play solo' })).toBeInTheDocument()
  })

  it('opens the game page at a game\'s link', async () => {
    vi.mocked(getGame).mockResolvedValue(NEW_GAME)

    renderAt(`/games/${NEW_GAME.id}`)

    expect(await screen.findByText('White to move')).toBeInTheDocument()
    expect(getGame).toHaveBeenCalledWith(NEW_GAME.id)
  })

  it.each(['/nope', '/games', '/games/1/moves'])('shows "Page not found" at %s', async (url) => {
    const { user } = renderAt(url)

    expect(screen.getByRole('heading', { name: 'Page not found' })).toBeInTheDocument()

    await user.click(screen.getByRole('link', { name: 'Go to the start page' }))

    expect(screen.getByRole('button', { name: 'Play solo' })).toBeInTheDocument()
  })
})
