# 0020. A player of a game is an account, player tokens and the old games go

- Status: Accepted; watchers and open friend games removed by [0021](0021-game-invites.md); `youPlay` removed from
  `GameResponse` by #295, since only players see a game ([0023](0023-only-players-see-a-game.md))
- Date: 2026-12-01

## Context
Since v2 a player proves their seat in a friend game with a secret token, kept in the browser's local storage and sent
as `Authorization: Bearer` (ADR 0015). The server stores its SHA-256 hash in a `players` row (game, color, token hash).
Solo games have no players: anyone with the link moves both sides. Losing the browser's storage loses the seat for
good, and nobody can find their games from another device.

v4 · M1 added accounts and a login session (ADR 0019), and everything now needs login. v4 · M2 (#70) makes the account
the seat: whoever is logged in is a player of a game or not, and no token is needed. This ADR records how. It replaces
ADR 0015, whose `players` table was made for this step ("when accounts arrive, a player row gets a user id").

The requirements, agreed on 2026-12-01:
- **Your account is your seat.** Player tokens are removed and `players` gets a user. Solo games get one player, the
  owner, who moves both sides. A logged-in user who opens a game link and isn't one of its players watches.
- **Old games are deleted** by a Flyway migration.
- Later milestones list a user's games (v4 · M3) and let friends invite each other (v4 · M4); both need to find a
  user's games quickly.

Several questions had to be answered: how a solo game's owner is stored, what the old games become, whether one user
may take both seats of a friend game, what the API answers, and how presence (ADR 0016) knows who is online.

## Options
How a solo game's owner is stored:
1. **A `players` row with no color**: every game, solo or friend, finds its players (and every user their games) in
   the same table, which is what "My games" (v4 · M3) reads. A unique `(game_id, user_id)` holds in every game, so the
   database itself keeps one user from taking two seats. A null color is the only special case, and it means "plays
   both sides".
2. **Two `players` rows, one per color, both for the owner**: "is the logged-in user the player to move?" then works
   unchanged for solo games, with no branch on the mode. But the same user in both seats is then normal, so the
   database can't refuse it in a friend game, `yourColor` has two answers in a solo game, and "My games" has to remove
   the duplicate.
3. **An `owner_id` column on `games`**, players only for friend games: no null color, but a user's games are in two
   places, so "My games" and every check of who may change a game look in both.

What the games stored before v4 become:
1. **Deleted** by the migration that adds the user to `players`: nothing to map, and `user_id` can be `not null`
   from the start. Nobody can find them anyway: they belong to no account, and a token can't tell which account
   should get it.
2. **Kept, without players**: the columns would have to allow null forever (or until another migration), every rule
   would need a case for "a game nobody owns", and those games would show up nowhere.

Whether one user may take both seats of a friend game:
1. **No**: a friend game is between two accounts. Joining your own game answers 409, like joining a full one.
   Trying both sides alone is what a solo game is for.
2. **Yes**: handy for testing on one laptop, but then "the opponent" in "My games" and the presence of "the other
   player" mean nothing, and it hides bugs where the two seats are mixed up.

How a non-player who tries to change a game is answered:
1. **401**, as with a missing token today: wrong now, because 401 means "not logged in", and the frontend treats
   that as an ended login (ADR 0019).
2. **403 "Not a player"**: the caller is known, but this game isn't theirs to change.

## Decision
**`players` gets a user**, in two migrations, so the frontend keeps working with its tokens until it drops them
(#206):
1. The first (#204) deletes all games (moves, players, games, in that order), adds `user_id`
   (`uuid not null references users`), makes `token_hash` nullable (tokens are still issued and checked), allows a null
   `color`, and adds the constraints below.
2. The second (#205), once the server decides by login, drops `token_hash`.

The constraints:
- `unique (game_id, user_id)`: one seat per user and game.
- `unique (game_id, color)` stays: one player per color.
- A partial unique index on `game_id` where `color is null`: at most one owner per solo game.
- An index on `user_id`, for a user's games (v4 · M3).

That a solo game has exactly one player with no color, and a friend game players with colors, is kept by the code
(`Game` creates the rows), not by the database: a check across two tables would need a trigger.

**A solo game has one player, its owner** (color null), created with the game. Only the owner moves, takes back
moves and leaves; everyone else who is logged in watches.

**A friend game** gets its creator as a player with a random color, as before. Joining ("Join as …", still a
deliberate step) makes the logged-in user the other player. Joining your own game answers 409 "Join not allowed".

**Who may change a game** is decided by the logged-in user instead of a token: "is the logged-in user the player to
move?" (moves), "is the logged-in user one of the players?" (resign, draw offers), "is the logged-in user the owner?"
(solo moves, take-backs, leaving). A logged-in user who isn't allowed gets **403** "Not a player" or "Not your turn".
401 is left to Spring Security, for a request without login.

**The API answer** (`GameResponse`):
- `playerToken` goes, and no request sends `Authorization: Bearer` any more.
- `yourColor` stays, computed from the logged-in user: their color in a friend game, null for a watcher and in a solo
  game (the owner plays both sides).
- New `whitePlayer` and `blackPlayer`: the usernames in the seats, null while a seat is empty. In a solo game both are
  the owner's, so the board can always say who plays.
- New `youPlay` (boolean): whether the logged-in user is a player of the game, so the frontend can tell the solo owner
  from a watcher, which `yourColor` alone can't.
- The pushed game (ADR 0016) is still built for "anyone who isn't a player": `yourColor` null, `youPlay` false.

**Presence by user** (replaces that part of ADR 0016): the STOMP handshake already needs login, so the connection
knows its user (the `Principal` of the handshake request). The browser sends no token in `CONNECT`. When a connection
subscribes to a game, and its user is a player there, the subscription holds that seat. Presence is still
`{ whiteOnline, blackOnline }`, pushed and kept in memory as before; solo games have no presence.

**Watchers** are every logged-in user who isn't a player of the game. The link is still what lets someone find a
game, now only for logged-in users, and watching needs no extra step.

## Consequences
- The deploy that runs this migration deletes every game, on the laptop and on the AWS data disk (ADR 0014). That
  can't be undone; there are only test games so far, and the release notes say so.
- A seat no longer depends on one browser: the same account on a phone and a laptop is the same player, and its
  seat can't be lost.
- Two tabs or two devices of the same user are one player: presence is online while any of their connections is.
- Testing a friend game on one laptop needs two accounts, in a normal and a private window or two browsers (as before,
  but now because of the session cookie, not local storage).
- Moves and other changes are now protected by the session cookie, so they need the CSRF header (ADR 0019), which
  `send` in `src/api/http.ts` already adds. The token's XSS risk from ADR 0015 is gone: nothing that grants a seat
  is readable by JavaScript.
- The frontend drops the tokens it kept in local storage (and can remove the old keys), and shows the players' names.
- The frontend takes `youPlay` only from its own REST answers, as it already does with `yourColor`: a push always
  says `false`, and copying it would turn the solo owner into a watcher after the first move and lock the board.
- `PlayerToken`, its hashing and the `WWW-Authenticate: Bearer` answer are removed from the backend.
- Every test that plays a game needs a logged-in user, and a friend game needs two (`LoggedInClient.signUp`).
- "My games" (v4 · M3) is a query on `players` by `user_id`, joined with `games`; the opponent is the other player
  row of the same game, or "Solo" when the color is null.
- A user can't play against themselves in a friend game. If that turns out to be needed for testing, it is one
  constraint and one check to drop.
