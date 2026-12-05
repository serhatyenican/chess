# 0023. Show a game only to its players, not to its invited user before they join

- Status: Accepted
- Date: 2026-12-05

## Context
ADR 0021 lets a game's players and its invited user see it, whatever its status: `GET /api/games/{id}` and the STOMP
topics refuse everyone else. The invited user's part had three uses: opening the game page before joining, where it
showed "anna invited you" and a "Join game" button; seeing a game they declined; and seeing one whose creator
cancelled the invite.

The app never takes the invited user to that page. On the start page, "Join" joins first and then opens the game, and
"Decline" stays on the start page. The game page before joining could only be reached by typing or pasting its URL,
and it cost a second condition in `Game.isVisibleTo`, an `invited` viewer in the browser with its case in every rule
of the page, a reconnect when the page's user joined, and their tests (#293).

## Options
1. **Keep the invited user's view**: a link to a game still works for its invited user, who can join from it. Keeps a
   view and a path that nothing in the app leads to.
2. **Only a game's players see it**: one rule for REST and STOMP, "are you a player?". The invited user joins and
   declines from the start page only; opening the game's link before joining answers 403, as for everyone else.

## Decision
Option 2. A game is visible only to its players, whatever its status. The invited user becomes a player by joining
(`POST /api/games/{id}/players`) and only then sees the game. This replaces "and to its invited user" in the "No
watchers" section of ADR 0021; the rest of ADR 0021 holds.

## Consequences
- `Game.isVisibleTo` goes: reading a game and subscribing to it ask `isPlayer`. The 403 says "Only the players of game
  … may see it".
- The invited user still gets the game in the answers to their own join and decline; only reading it later and
  subscribing to it are refused. A declined game, and one whose invite was cancelled, stays visible to its creator.
- The browser loses the `invited` viewer, the game page's "Join game" button, and the reconnect after joining on the
  page: the page's user plays the game from the moment it opens.
- A link to a waiting game is no way in for the invited user: they find the invite on the start page (ADR 0021).
