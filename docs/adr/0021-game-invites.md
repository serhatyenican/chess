# 0021. Start a friend game for one named opponent, without a friends list and without watchers

- Status: Accepted; the invited user's view of a game removed by [0023](0023-only-players-see-a-game.md)
- Date: 2026-12-02

## Context
Since v2 a friend game is started by one player, who sends its link; whoever opens the link first and clicks
"Join as …" becomes the opponent, and everyone else with the link watches (ADR 0015, ADR 0016, ADR 0020). Since v4 ·
M2 every player is an account (ADR 0020), and v4 · M3 lists a user's games on the start page. Starting a game with
someone still means sending them a link through another app.

v4 · M4 (#70) was first planned as "Friends": add friends by username, then invite a friend to a game. While building
it (2026-12-02) the goal was put more simply: **start a game with someone easily, without sharing a link.** The
requirements, agreed on 2026-12-02:
- A friend game is started for one opponent, chosen by typing their username or by picking someone you played before.
- Both players know whom they play.
- The invited user finds the invite in a list on the start page and joins or declines it.
- No friends list, no chat, no notifications.

The questions this ADR answers: whether a friends list is needed, whether open games (anyone with the link may join)
stay, how an invite is stored and listed, how one is declined or cancelled, where recent opponents come from, whether
anyone may still watch a game, and what "friend game" means now.

## Options
Whether inviting needs a friends list:
1. **A friends list with friend requests** (one user asks, the other accepts): the usual social model, and it keeps
   strangers from inviting you. But it is two steps before the first game, a new table, its own API and page, and
   requests that sit unanswered.
2. **A one-sided friends list** (you add anyone, like following): one step fewer, but it is still a list to keep, and
   it doesn't decide anything: you could invite someone who isn't on it just as well.
3. **"Accepting an invite makes you friends"**: no extra step, but a friends list that fills itself is just "people
   you played", which can be read from the games themselves.
4. **No friends list**: you invite a user by username, or pick someone you played before. Nothing to accept except
   the game. chess.com, too, lets you challenge any user without being friends.

Whether open games stay next to invites:
1. **Both**: a friend game with an `opponent` is for that user, one without is open to whoever has the link first.
   Two ways to start a game, two join rules, and the start page has to explain the difference.
2. **Every friend game has a named opponent**: one way to start, one join rule ("are you the invited user?"), and both
   players know whom they play before the first move. A link that got around can't put a stranger in the seat.

How an invite is stored:
1. **`games.invited_user_id`**: a friend game waiting for its opponent *is* the invite. Joining, declining and
   cancelling are changes of that game (its status or its second player), so they raise `version` and are pushed like
   any change (ADR 0016), and nothing has to be kept in step with a second table.
2. **An `invites` table** (from, to, game, state): room for invites without a game, or several per game, which nobody
   needs. Every change of an invite would also have to change its game in the same transaction.

Where recent opponents come from:
1. **Read from `players`**: the other player of each of your friend games with both seats taken, each once, newest
   first. One query, no new table, never out of date.
2. **A stored list**, updated when a game starts: a second copy of what `players` already knows.

How an invite ends without a game:
1. **The invited user declines** with `PATCH /api/games/{id}` and status `DECLINED`, the way resigning and agreeing a
   draw are status changes (ADR 0017). A new status, not `LEFT`, so "My games" can say "Declined" and so the creator
   sees why the game never started.
2. **The creator cancels** by leaving the waiting game (`PATCH` status `LEFT`), which a friend game's player may already
   do while it waits. No new endpoint and no new status.
3. **`DELETE` of the game or of an invite resource**: the game would vanish from "My games", and with option 1 of the
   storage question there is no invite resource to delete.

How the invited user finds their invites:
1. **`GET /api/invites`**: the waiting games you are invited to, with who invited you and the time control. Its own
   answer type, shaped for the list on the start page.
2. **A filter on `GET /api/games`** (for example `?invited=me`): one endpoint fewer, but "My games" lists games you
   play, with a result and an opponent, while an invite is a game you don't play yet. Mixing them gives one endpoint
   two meanings and two answer shapes.

Whether anyone may still watch a game:
1. **Every logged-in user with the link watches** (ADR 0020): with open games gone, the link is no longer how anyone
   reaches a game, so watching would only serve someone who got the link passed on, a use nobody asked for. It still
   costs a watcher view in the browser and a case in every rule.
2. **Only a game's players see it**, and its invited user. Everyone else gets 403. Watching can come back later as its
   own feature, with its own way to find games to watch.

## Decision
**No friends list.** Anyone may invite anyone by username; the start page also offers recent opponents. There is
nothing to accept except the game itself.

**Every friend game has a named opponent.** `POST /api/games` takes `opponent`, a username, for a friend game: an
unknown user or yourself answers 422, `opponent` in a solo game 400. The game stores the user in
`games.invited_user_id` (nullable, references `users`); only that user may join, everyone else gets 403 "Not
invited". `GameResponse` names the invited user, so the waiting game can say whom it waits for.

**Recent opponents** are `GET /api/opponents`: the usernames of the other players of your friend games with both seats
taken, each once, most recent game first, at most 10, read from `players`.

**My invites** are `GET /api/invites`: the friend games still waiting for you, newest first, with the game id, who
invited you, the time control and when. A joined, declined or cancelled invite is no longer listed. The list is
loaded with the start page: no push, no notifications.

**Declining** is `PATCH /api/games/{id}` with status `DECLINED`, a new `GameStatus` (and a migration for the status
check constraint); only the invited user may decline (403 otherwise), and only while the game waits (422 "Resign
instead" once they have joined, as for leaving a game with both players). **Cancelling** is the creator leaving the
waiting game (`PATCH` status `LEFT`), as today. Either way the game has ended, is pushed like any change, and can't be
joined.

**No watchers.** A game is visible only to its players and to its invited user, whatever its status: `GET
/api/games/{id}` answers everyone else 403 "Not a player", and so does subscribing to its STOMP topics (an `ERROR`
frame). The invited user keeps seeing a game they declined, or whose invite was cancelled: their browser reads the game
again with `GET` after each change (ADR 0016), so "only while it waits" would answer their own decline with 403, and
nobody else would gain anything from it. This replaces "every logged-in user who isn't a player watches" in ADR 0020 and the watchers of ADR 0016.
The pushed game stays as it is, built as nobody's view (`yourColor` null, `youPlay` false): each browser still reads
its own view with `GET`.

**No expiry, no limit.** An invite waits until it is joined, declined or cancelled. Anyone may invite anyone, as often
as they like: there are only test users so far, and limits can come when there is a reason for them.

**Naming.** The start page says "Invite a player" instead of "Play a friend". In the code and API `mode: FRIEND` and
"friend game" stay, and mean "a game against another person", not "against someone on a friends list": renaming them
would change stored values, the API types and many tests for no change anyone can see.

**The steps** keep the app working after every PR: `opponent` is optional first (#211), so the browser keeps starting
open games until it sends `opponent` (#227); then it becomes required and the open join goes (#237). Watching is removed
only after that (#238 REST, #239 STOMP, #240 browser), because until #237 an open game must be readable by the one who
is about to join it.

## Consequences
- Starting a game with someone needs only their username; the link is still the address of a game, but no longer how
  the opponent gets in.
- Strangers can invite you, and nothing stops repeated invites. Acceptable while the users are a handful of testers;
  blocking or limits are their own feature if they are ever needed.
- An invite is found only by loading the start page; someone waiting on the start page doesn't see a new invite until
  they reload. Pushing invites would need a per-user STOMP topic, which can come later.
- An invite nobody answers stays in the invited user's list, and in the creator's "My games" as a waiting game, until
  one of them ends it.
- `GameStatus` gets `DECLINED`, and the frontend has to show it (in "My games" and on the game page).
- The watcher view goes from the frontend, and opening someone else's game says it isn't yours. ADR 0016's
  "anyone with the link may subscribe" and ADR 0020's "watchers" no longer hold; presence counts only players.
- The tests' `watcherFor` user becomes a user who may not see the game, and tests that start friend games go through
  one helper (#236), so that requiring an opponent (#237) changes one place.
- `mode: FRIEND` now always means "for a named opponent"; the word "friend" in the code is about the kind of game, not
  about a relationship between users.
