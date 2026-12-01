# 0018. Keep game clocks on the game row, end games on time with a scheduled job

- Status: Accepted
- Date: 2026-12-01

## Context
v3 adds timed games (#69). Until now a game has no notion of time: a player can think as long as they like, and a game
only ends through a move, resigning, a draw or leaving. Clocks touch the stored data, the API and, for the first time,
work the server does without a request. The choices are written down before coding, as for ADR 0016 and 0017.

The requirements, agreed on 2026-12-01:
- **Time controls, a fixed list:** No limit (the default), **3+2, 5+0, 10+0, 10+5, 30+0** (minutes, plus seconds of
  increment added after each move). No custom times.
- **Only friend games can be timed.** Solo games never are.
- **When the clocks run:** no clock runs while the game waits for its second player, nor while White thinks about the
  first move. After White's first move Black's clock starts, and from then on the clocks swap after every move.
- **A player who closes the tab or loses the connection keeps their clock running.**
- **Time up means the opponent wins**, always. There is no "the opponent can't checkmate, so it's a draw" rule.
- **The server's clock is the truth**, as the server is the authority on the rules. The time a move takes to reach the
  server counts against the player who moves. The browser counts down on its own between updates, and each update
  corrects it.
- **The server ends a game by itself** when a clock reaches zero, even if nobody does anything, and pushes the result.
- **Simple look:** the opponent's clock above the board, yours below; the running one highlighted, red under
  10 seconds; no sounds; the result reads "White wins on time". Visual polish later.

Constraints from earlier decisions:
- Every change of a game is pushed as the whole game after it commits, and browsers order updates by the game's
  `version` (ADR 0016).
- Concurrent changes of a game are caught by optimistic locking on the `games` row (ADR 0011) and answered with 409.
- The server runs as a single instance (ADR 0013).

## Options
How a time control is written in the API:
1. **An enum of names** (`BLITZ_3_2`, `RAPID_10_5`, ...): the list is closed by the type itself, but custom times later
   would need a new API shape.
2. **An object** `{"minutes": 3, "incrementSeconds": 2}`, checked against the list: one more check in the service, but
   custom times later only need that check relaxed.

Where the clock state lives:
1. **In memory**, a timer per game: precise and simple to read, but lost when the server restarts, so it would have to
   be rebuilt from the database at startup, and its changes wouldn't raise the game's `version`.
2. **On the `games` row**: every clock change is a change of the game, so it raises `version` and is pushed like any
   other change, and it survives a restart.

What is stored for the running clock:
1. **Time left, updated continuously**: needs a write every second per game.
2. **Time left at the start of the turn, plus when the turn started**: the current value is computed when needed; the
   row only changes on a move or when the game ends.

How a game ends on time when nobody does anything:
1. **Only check when a request arrives**: no background work, but if the player whose clock runs is gone, the opponent
   would never see the result.
2. **A timer per game in memory** that fires at the deadline: precise, but lost on a restart (as above).
3. **A scheduled job** that regularly looks for games whose deadline has passed: up to one run interval late, but the
   deadline is in the database, so it survives a restart and needs no rebuilding.

Network delay:
1. **Lag compensation**, as on Lichess: the browser measures its delay and the server gives some of it back. Fairer
   on slow connections, but needs clock sync and trust in what the browser reports.
2. **None**: the server measures from its own clock only. Simple; a slow connection costs its player a few
   milliseconds per move.

## Decision

**Stored on the `games` row**, new nullable columns, all null for solo and untimed games:

| Column | Meaning |
| --- | --- |
| `initial_seconds`, `increment_seconds` | the time control, e.g. 180 and 2 for 3+2 |
| `white_time_left_ms`, `black_time_left_ms` | each side's time left **at the start of the current turn** |
| `turn_started_at` | when the running clock started; null while no clock runs (before White's first move, after the end) |
| `clock_deadline` | when the running clock reaches zero (`turn_started_at` + the mover's time left); indexed, for the job below |

**On every move** of a timed game: the mover's time left becomes the stored time left minus (now -
`turn_started_at`), plus the increment; then `turn_started_at` becomes now and `clock_deadline` the moment the other
side's time runs out. White's first move only starts Black's clock: White's time stays as it was, without increment.

**The current time comes from an injected `java.time.Clock` bean**, so tests use a fixed or hand-moved clock instead
of waiting real seconds.

**Ending on time, two ways:**
1. **A scheduled job** (Spring `@Scheduled`, every second) finds games `IN_PROGRESS` whose `clock_deadline` has passed,
   ends each as `TIMEOUT` with the other side as winner, in its own transaction, and publishes the same event as every
   other change, so the result is pushed after the commit.
2. **A move that arrives after the deadline**, before the job has run, is not played: the game ends as `TIMEOUT` and
   the move is answered with 409 "Game over", like any move on a finished game, with a detail that the time ran out.
   The ending must be stored and pushed even though the request fails. This closes the job's gap of up to one second.

**API:**
- `POST /api/games` takes an optional `timeControl`:
  `{"mode": "FRIEND", "timeControl": {"minutes": 3, "incrementSeconds": 2}}`. Null or missing means no limit. Only the
  six listed pairs are accepted (400 otherwise), and a time control on a solo game is refused (400).
- `GameResponse` gets `timeControl` (nullable, the same shape), `whiteTimeLeftMs` and `blackTimeLeftMs` (nullable),
  and `runningClock` (`WHITE`/`BLACK`, nullable). The times are computed when the answer is built, so the running
  side's value is already reduced by the time since its turn started. The browser counts `runningClock` down from the
  moment the answer arrives. It needs no clock sync with the server, because it never compares its own time with the
  server's.
- A new status `TIMEOUT`. **Winner rule** (replacing the one in ADR 0017): a game has a winner exactly when its status
  is `CHECKMATE`, `RESIGNED` or `TIMEOUT`.
- Every other ending (checkmate, stalemate, resigning, leaving, an agreed draw) stops the clocks: `turn_started_at` and
  `clock_deadline` become null, and the time left stays as it was at that moment.

**Races:** the job and a move can change the same game at the same moment. The game's `@Version` makes one of them
fail: a failed job run tries again on its next run (if the move won, the deadline has moved and the game isn't due
any more), and a move that loses gets 409 as today.

**Not taken, on purpose:** lag compensation (left for later), custom times, and the "can't checkmate, so draw" rule.

## Consequences
- Clock changes need no new push type and no new ordering: a move, a timeout and the end of a game all raise `version`
  and are pushed as the whole game (ADR 0016). A reload or a reconnect shows the right times from the `GET`.
- The server does work without a request for the first time. The job queries every second; with the index on
  `clock_deadline` that query is cheap. With more than one server instance the job would run on each, and optimistic
  locking would let only one win per game; something like ShedLock would be worth it then, not now.
- A game can be up to one second late in ending on time, but never ends late for a move: a late move ends it at once.
- A new Flyway migration adds the columns, the index and the status. `games_winner_when_won` is widened to `TIMEOUT`,
  and new checks keep the clock columns consistent: all null for an untimed game, and `turn_started_at` and
  `clock_deadline` set only while the game is `IN_PROGRESS`.
- Code that needs the current time takes it from the `Clock` bean. `Instant.now()` calls that remain (for example
  `updatedAt`) can move to it when they're touched.
- Lag compensation, custom times or a clock for solo games can be added later without changing the stored model: the
  first changes how the elapsed time is measured, the second only relaxes the check of the list.
