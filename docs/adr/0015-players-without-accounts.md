# 0015. Identify the players of a game by a secret token, without accounts

- Status: Accepted
- Date: 2026-11-30

## Context
In v1 one person moves both sides, so anyone with a game's link may move. v2 · M2 adds "Play a friend": two people
on two devices, each playing one color. The server now has to decide who may move which side, and that is a
security decision: without it, anyone who has the link (the opponent, or someone they forwarded it to) could move
for both sides.

There are no accounts yet (they come in a later version), so a player can't be identified by a login. Whatever we
choose has to work for a stranger who just opened a link, and should leave room for accounts to take over later.

Several questions had to be answered together: how the browser proves it is a player, how the server stores that
proof, where players live in the database, how someone becomes a player, and what everyone else sees.

## Options
How the browser proves it is a player:
1. **A cookie** set by the server: the browser sends it by itself, and an `HttpOnly` cookie can't be read by
   JavaScript. But a cookie belongs to the whole site, so two tabs of one browser are the same person: testing both
   players on one laptop needs two browsers or a private window. A cookie is also sent along when another site makes
   the request, so moves would need CSRF protection.
2. **A token in a header** (`Authorization: Bearer <token>`), kept by the frontend: each tab can hold the token of a
   different player, and another site can't make the browser send the header (no CSRF). The frontend must store the
   token and add it to every request that needs it, and JavaScript on our page can read it.

How the server stores the token:
1. **In plain text**: simple, but anyone who reads the database (a leaked backup, a stray query result) can move for
   every player.
2. **As a SHA-256 hash**: the server hashes the token it receives and compares hashes, so the database holds nothing
   that works as a token. A fast hash is enough here: slow hashes like bcrypt exist for passwords, because people
   pick guessable ones that can be found by trying many. A 32-byte random token can't be guessed, however fast the
   hash.

Where players live in the database:
1. **Two token columns on `games`** (`white_token_hash`, `black_token_hash`): no new table, but a player has no row
   of its own that an account could point to later.
2. **A `players` table** (game, color, token hash), at most one player per color in a game: one more table and join,
   but when accounts arrive a player row gets a user id, and the rest stays.

How someone becomes a player:
1. **Join on opening the link**: the second person to open the link becomes the opponent. But then anyone who opens
   it first (a link preview in a chat app, a curious friend) takes the seat.
2. **A "Join as …" button**: opening the link only shows the game; joining is a deliberate step.

Which color the creator plays:
1. **The creator chooses**: one more choice before the game starts.
2. **Random**: as in a casual game between friends; the joiner gets the other color. Choosing can be added later.

## Decision
- **Token:** 32 random bytes from `SecureRandom`, encoded as base64url (43 characters), sent as
  `Authorization: Bearer <token>`.
- **Stored as a SHA-256 hash** in the database, never in plain text.
- **Returned once,** in the answer that creates the player (creating the game for the first player, joining for the
  second). The frontend keeps it in the browser's local storage, per game. If the storage is lost, that person can
  only watch the game: without accounts there is no way to get a seat back.
- **A `players` table** with the game, the color and the token hash, one player per color and game.
- **The creator gets a random color; the joiner gets the other one.** The joiner presses a "Join as …" button;
  opening the link alone never makes anyone a player.
- **Watchers** are everyone without a token for the game. They read the game like the players do: the link is the
  secret that grants reading, the token grants moving.
- **No moves until both players have joined.** This is derived from the number of players, so `games.status` gets no
  new value.
- **Solo games have no players and no token,** and work exactly as in v1: anyone with the link moves both sides.

## Consequences
- Who may move is decided on the server for every move, as all rules are (only the player of the side to move, with
  the right token, in a game that has both players).
- Two players can be tested in two tabs of one browser, since each tab holds its own token.
- No CSRF protection is needed for moves, because a header can't be added by another site. In return, the token in
  local storage can be read by any script running on our page, so XSS would leak it. React escapes rendered text by
  default, and we don't add third-party scripts to the page.
- A leaked database leaks no tokens. A leaked token gives one seat in one game, nothing more.
- Losing the browser's storage (clearing site data, another device, a private window that was closed) loses the seat
  for good. That is accepted until accounts exist.
- The token must never be logged, and it is in no URL, so it doesn't end up in browser history or CloudFront logs.
- The token is returned only once, so the API has no endpoint that reads it back; a game's answer only says which
  colors are taken.
- When accounts arrive, a player row gets a user id, and a logged-in user is recognized by their account instead of
  (or as well as) the token.
- The link still grants reading. Anyone it is forwarded to can watch, but not move.
