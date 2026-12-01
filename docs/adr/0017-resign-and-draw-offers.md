# 0017. Resign and agree draws as game state changes, draw offers as a sub-resource

- Status: Accepted; the winner rule is widened to `TIMEOUT` by [0018](0018-game-clocks.md)
- Date: 2026-12-01

## Context
Since v2 · M2 two people play a game from two devices, but the only way to end a game early is "Leave"
(`PATCH /api/games/{id}` with `{"status": "LEFT"}`), which ends it without a winner. In a game between two players
that is wrong: the one who gives up should lose, and two players should be able to agree on a draw. v2 · M4 adds
resigning, offering a draw, and accepting, declining or withdrawing an offer.

ADR 0010 left resigning open on purpose: a real action that doesn't fit a resource "is discussed first, and may need
a new ADR". The choices shape the API, the stored data and the frontend together, so they are written down before
coding. Two constraints come from earlier decisions:
- The server knows who calls from the player token (ADR 0015), so a request never needs to say which color it is
  from.
- Every change is pushed to the game's topic as the whole game after it commits, and browsers order updates by the
  game's `version` (ADR 0016). Browsers don't send STOMP messages; changes go through REST.

## Options
For resigning:
1. **Action URL** (`POST /api/games/{id}/resign`): reads clearly, but it is a verb, the pattern ADR 0010 rejected for
   leaving.
2. **`PATCH /api/games/{id}`** with `{"status": "RESIGNED"}`: like leaving, a change to what the game becomes. The
   server takes the loser from the token and sets the winner itself.

For the draw offer:
1. **A field on the game, written with `PATCH`** (`{"drawOfferedBy": "WHITE"}`): one endpoint for everything, but the
   client writes a color the server must then check against the token, and one endpoint mixes two kinds of change
   (ending the game, and an offer that leaves it running).
2. **A sub-resource `/api/games/{id}/draw-offer`**: an offer exists or doesn't, which is exactly what `POST` (create
   it) and `DELETE` (remove it) say. The body is empty; the offerer comes from the token.
3. **Offers only over STOMP**: the connection is already open, but browsers would have to send messages, which ADR
   0016 rejects, and the offer would need its own push type and its own error handling.

For accepting an offer:
1. **`POST /api/games/{id}/draw-offer/acceptance`** or a similar action: a second sub-resource for one click.
2. **`PATCH /api/games/{id}`** with `{"status": "DRAW_AGREED"}`: the same shape as resigning and leaving; the server
   only allows it while the caller has an open offer from the opponent.

Where the offer is stored:
1. **In memory**, like presence: no schema change, but an open offer would vanish when the server restarts, and its
   changes would not raise the game's `version`, so they'd need their own push and ordering.
2. **A nullable column `draw_offered_by` on `games`**: an offer change is a change of the game row, so it raises
   `version` and is pushed like any other change, with no new push type.

## Decision
The API, following ADR 0010's style:

| Request | Who | What happens |
| --- | --- | --- |
| `PATCH /api/games/{id}` `{"status": "RESIGNED"}` | a player of a friend game with both players | the game ends, the **other** player wins |
| `PATCH /api/games/{id}` `{"status": "LEFT"}` | anyone in a solo game, or a player of a friend game that **still waits** for its second player | as before, no winner (in a waiting game there is nobody to win) |
| `POST /api/games/{id}/draw-offer` | a player of a friend game with both players | the caller offers a draw; 201 with the game |
| `DELETE /api/games/{id}/draw-offer` | either player | the offerer withdraws the offer, the other player declines it; 200 with the game |
| `PATCH /api/games/{id}` `{"status": "DRAW_AGREED"}` | the player the offer was made **to** | the game ends in a draw |

- **Resign and accept are status changes** (`PATCH`), like leaving: they are what the game becomes. The body has no
  color; the server knows who called from the token and sets the winner.
- **The draw offer is a small sub-resource**, `/draw-offer`, created with `POST` and removed with `DELETE`. There is
  at most one open offer at a time.
- **A move answers an offer**, as in over-the-board chess: when the player the offer was made to plays a move instead
  of accepting, the offer is gone. The offerer may offer and then move; the offer stays for the opponent to answer.
- **No limit on repeated offers** for now. A rate limit can wait until someone abuses it.
- **In a friend game in progress with both players, `LEFT` is refused** with 422 and a hint to use `RESIGNED`, so a
  game can't end without a winner by mistake. The frontend's button in that case reads "Resign".
- **Stored data:** two new statuses, `RESIGNED` and `DRAW_AGREED`, and a nullable column `draw_offered_by`
  (`WHITE`/`BLACK`) on `games`. The game answer shows the open offer, so both browsers and watchers see it.
- **Winner rule:** a game has a winner exactly when its status is `CHECKMATE` or `RESIGNED` (widened to `TIMEOUT` by
  [ADR 0018](0018-game-clocks.md)).

## Consequences
- The API keeps one style: every way a game ends is a `PATCH` of its status, and the server decides which changes the
  caller may make. The `PATCH` rules grow (who may set which status in which kind of game); each is spelled out in its
  issue and tested, as ADR 0010 asks.
- Offering, withdrawing, declining and moving past an offer all raise the game's `version` and are pushed as the whole
  game (ADR 0016). Browsers need no new message type, and an open offer survives a server restart and a reload.
- New Flyway migrations add the statuses and the column. The check constraint `games_winner_only_on_checkmate` from
  V1 must be replaced by one that allows a winner for `RESIGNED` too, and a new check allows `draw_offered_by` only
  while the game is `IN_PROGRESS`.
- A finished game never has an open offer: ending the game in any way clears it.
- Watchers see an offer but can't make or answer one: a request without a player token of that game is refused with
  401, like a move (ADR 0015).
- Solo games have no players, so they have no resigning and no draw offers; "Leave" stays their only early ending.
- More kinds of draws (threefold repetition, the fifty-move rule) would be new statuses next to `STALEMATE` and
  `DRAW_AGREED`, without changing this API.
