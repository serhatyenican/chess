import { act, screen } from '@testing-library/react'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import type { Game } from '../api/game'
import { FRIEND_GAME_WAITING, GAME_AFTER_E4, GAME_TIMEOUT, NEW_GAME } from '../test/games'
import { liveGame } from '../test/liveGame'
import { openGame } from '../test/openGame'

// Both clocks next to the board (ADR 0018): the running one counts down from the server's values, a new version of
// the game corrects both, and games without a time limit have no clocks. Also how a game lost on time is shown. The
// countdown is driven by fake timers.

vi.mock('../api/games')

beforeEach(() => {
  // Only the interval and performance.now, which the countdown uses; React and Testing Library keep their real timers.
  vi.useFakeTimers({ toFake: ['setInterval', 'clearInterval', 'performance'] })
})

afterEach(() => {
  vi.useRealTimers()
  vi.resetAllMocks()
  vi.restoreAllMocks()
})

/** A 3+2 game after 1. e4, both players joined, as Black sees it: Black's clock runs. */
const BLACK_TO_MOVE: Game = {
  ...FRIEND_GAME_WAITING,
  ...GAME_AFTER_E4,
  mode: 'FRIEND',
  waitingForOpponent: false,
  yourColor: 'BLACK',
  timeControl: { minutes: 3, incrementSeconds: 2 },
  whiteTimeLeftMs: 180_000,
  blackTimeLeftMs: 180_000,
  runningClock: 'BLACK',
}

/** The same game without a time limit. */
const UNTIMED: Game = {
  ...BLACK_TO_MOVE,
  timeControl: null,
  whiteTimeLeftMs: null,
  blackTimeLeftMs: null,
  runningClock: null,
}

function clock(name: 'White' | 'Black') {
  return screen.getByRole('timer', { name: `${name}'s clock` })
}

/** The clocks on the page, top to bottom, by whose they are. */
function clockOrder(): string[] {
  return screen.getAllByRole('timer').map((timer) => timer.getAttribute('aria-label') ?? '')
}

function advance(ms: number) {
  act(() => vi.advanceTimersByTime(ms))
}

describe('the clocks', () => {
  it('count down only the running side', async () => {
    await openGame(BLACK_TO_MOVE)
    expect(clock('Black')).toHaveTextContent('3:00')

    advance(3_000)

    expect(clock('Black')).toHaveTextContent('2:57')
    expect(clock('White')).toHaveTextContent('3:00')
  })

  it('highlight the running clock', async () => {
    await openGame(BLACK_TO_MOVE)

    expect(clock('Black')).toHaveStyle({ fontWeight: '700' })
    expect(clock('White')).toHaveStyle({ fontWeight: '400' })
  })

  it('start over from the server\'s values when a move is pushed', async () => {
    await openGame(BLACK_TO_MOVE)
    advance(4_000)

    liveGame.push({ ...BLACK_TO_MOVE, version: 3, yourColor: null, blackTimeLeftMs: 178_000, runningClock: 'WHITE' })

    expect(await screen.findByRole('timer', { name: "Black's clock" })).toHaveTextContent('2:58')
    advance(1_000)
    expect(clock('White')).toHaveTextContent('2:59')
    expect(clock('Black')).toHaveTextContent('2:58')
  })

  it('show tenths and turn red under ten seconds', async () => {
    await openGame({ ...BLACK_TO_MOVE, blackTimeLeftMs: 10_500 })
    expect(clock('Black')).not.toHaveStyle({ color: 'rgb(198, 40, 40)' })

    advance(600)

    expect(clock('Black')).toHaveTextContent('0:09.9')
    expect(clock('Black')).toHaveStyle({ color: 'rgb(198, 40, 40)' })
  })

  it('stop at 0:00 and wait for the server to end the game', async () => {
    await openGame({ ...BLACK_TO_MOVE, blackTimeLeftMs: 1_000 })

    advance(5_000)

    expect(clock('Black')).toHaveTextContent('0:00.0')
    expect(screen.getByText('Your turn')).toBeInTheDocument()
  })

  it('show the final times once the game has ended on time', async () => {
    await openGame(GAME_TIMEOUT)

    advance(5_000)

    expect(clock('White')).toHaveTextContent('3:00')
    expect(clock('Black')).toHaveTextContent('0:00.0')
    expect(clock('Black')).toHaveStyle({ fontWeight: '400' })
  })

  it('show the opponent\'s clock above the board and the player\'s own below', async () => {
    await openGame(BLACK_TO_MOVE)
    expect(clockOrder()).toEqual(["White's clock", "Black's clock"])
  })

  it('show Black above and White below to a watcher', async () => {
    await openGame({ ...BLACK_TO_MOVE, yourColor: null })
    expect(clockOrder()).toEqual(["Black's clock", "White's clock"])
  })

  it.each([
    ['a solo game', NEW_GAME],
    ['a friend game without a time limit', UNTIMED],
  ])('are not shown in %s', async (_case, game) => {
    await openGame(game)
    expect(screen.queryAllByRole('timer')).toEqual([])
  })
})

describe('the result of a timeout', () => {
  /** Black's time ran out in BLACK_TO_MOVE, as pushed to everyone. */
  const BLACK_RAN_OUT: Game = {
    ...BLACK_TO_MOVE,
    version: 3,
    yourColor: null,
    status: 'TIMEOUT',
    winner: 'WHITE',
    blackTimeLeftMs: 0,
    runningClock: null,
    legalMoves: [],
  }

  it('tells the player who ran out, when it is pushed, with their clock at zero', async () => {
    await openGame(BLACK_TO_MOVE)

    liveGame.push(BLACK_RAN_OUT)

    expect(await screen.findByText('You ran out of time. White wins.')).toBeInTheDocument()
    expect(clock('Black')).toHaveTextContent('0:00.0')
  })

  it('tells the winner who ran out', async () => {
    await openGame({ ...BLACK_TO_MOVE, yourColor: 'WHITE' })

    liveGame.push(BLACK_RAN_OUT)

    expect(await screen.findByText('Black ran out of time. You win!')).toBeInTheDocument()
  })

  it('tells a watcher who ran out and who won', async () => {
    await openGame({ ...BLACK_TO_MOVE, yourColor: null })

    liveGame.push(BLACK_RAN_OUT)

    expect(await screen.findByText('Black ran out of time. White wins.')).toBeInTheDocument()
  })
})
