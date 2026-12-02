# 0016. Push live game updates over STOMP

- Status: Accepted; presence by token replaced by [0020](0020-players-are-accounts.md), watchers removed by
  [0021](0021-game-invites.md)
- Date: 2026-11-30

## Context
ADR 0003 decided that v2 pushes moves over WebSockets with STOMP, but left the details open. Since v2 · M2, two
people play a game from two devices, and each one only sees the other's move after reloading the page. v2 · M3 makes
changes appear on their own, and shows whether the opponent is online.

STOMP is a small messaging protocol on top of a WebSocket: a client sends `CONNECT`, then `SUBSCRIBE`s to
destinations such as `/topic/games/{id}`, and receives every `MESSAGE` the server sends there. Spring supports it with
`@EnableWebSocketMessageBroker`.

Several questions had to be answered together, because they shape both the server and the frontend: where the
browser connects, which broker delivers the messages, what is sent, when and to whom, how a browser that was offline
for a moment catches up, how it puts messages in order, and how it learns whether the opponent is online.

## Options
Endpoint:
1. **Plain WebSocket** at `/api/ws`: one URL, which CloudFront already sends to the server (`/api/*`, ADR 0013).
2. **With a SockJS fallback**: SockJS emulates a WebSocket with HTTP requests where WebSockets don't work. Every
   current browser has WebSockets, and SockJS adds a second set of URLs to route and test.

Broker:
1. **Simple broker**, in the app's memory: no extra service. It only knows the subscribers of its own server.
2. **External broker** (RabbitMQ, ActiveMQ) relayed by Spring: needed once several servers must reach each other's
   subscribers, but one more container to run, configure and secure.

What is pushed:
1. **The whole game**, the same `GameResponse` that `GET /api/games/{id}` returns: the browser applies it directly,
   with no extra request. But one message goes to everyone, so it can't contain anything meant for one caller.
2. **Only "the game changed"**, after which every browser loads it with `GET`: each browser gets its own answer, but
   every change causes one request per viewer, and the update takes a round trip longer.

How moves reach the server:
1. **REST, as now**: validation, error answers (400, 401, 403, 409, 422) and their tests stay as they are.
2. **STOMP messages**: the connection is already open, but every rule and error answer would need a second
   implementation that reports errors as messages instead of HTTP statuses.

Ordering of updates:
1. **By `moveCount`** (the number of moves played): easy to understand, but joining and leaving don't add a move, so
   two states with the same number of moves can't be told apart.
2. **By the game's `version`**, the optimistic locking counter (ADR 0011): it goes up with every saved change. A move
   changes the FEN, leaving changes the status, and joining sets the game's `updatedAt` (`Game.join`).

## Decision
- **Endpoint `/api/ws`**, plain WebSocket, no SockJS. Spring's default check that a connection comes from our own
  site stays on, so another website can't open a connection in a visitor's browser.
- **Simple broker.** Enough for one server; this is the point to revisit when there are several.
- **One topic per game, `/topic/games/{id}`.** Anyone with the link may subscribe, players and watchers, as anyone
  with the link may `GET` the game: the link is the secret that grants reading (ADR 0015).
- **The whole game is pushed**, as a `GameResponse` with `yourColor` and `playerToken` always `null`, because a
  broadcast has no single caller. The browser keeps its own color from the answer it got over REST.
- **When:** after every change (join, move, leave), and only **after the transaction commits**, so nobody is told
  about a change that is then rolled back. A rejected request pushes nothing. `GameService` doesn't know about STOMP
  (ADR 0003): it publishes a Spring event, and a `@TransactionalEventListener`, which runs after the commit, sends the
  game.
- **Catching up:** STOMP doesn't replay messages a browser missed while it was disconnected. A browser that connects
  or reconnects subscribes first and then loads the game once with `GET`, so no change falls into the gap between
  the two.
- **Ordering:** `GameResponse` carries the game's `version`. The version only decides about the game state: a
  browser ignores a game state whose version isn't higher than the one it shows, for example a slow REST answer that
  arrives after a newer push. The browser's own color is not part of that rule: a REST answer always sets it, even
  when its game state is stale.
- **Moves stay on REST.**
- **Presence** (whether each player is online): the browser sends its player token in the STOMP `CONNECT` frame. The
  server remembers which connection belongs to which player of which game, and pushes `{ whiteOnline, blackOnline }`
  to `/topic/games/{id}/presence` whenever that changes, and when someone subscribes. STOMP heartbeats every 10
  seconds in both directions notice a connection that died without closing, such as a phone that went to sleep.
  Presence is kept in memory, not in the database.

## Consequences
- A move appears on the other screens about as fast as the REST answer reaches the player who made it, with no
  polling and no reload button.
- With several servers, each would only push to the browsers connected to it, and only know their presence. Moving
  to an external broker (and shared presence) is then needed; the topics and messages can stay the same.
- A pushed message must never contain a token. The pushed answer is built by the factory for "anyone who isn't a
  player" (`GameResponse.of`), and a test checks that the message has no token.
- The REST answer and the push for the same change carry the same `version`, so the browser applies the game state
  of whichever arrives first and ignores the other's. The joiner's color still comes from the REST answer of the
  join, even when the push for the join arrived first; without that, the push (`yourColor: null`) would win and the
  joiner would stay a watcher until they reload. The version in a REST answer must be the one after the commit
  (joining raises it only at the commit); a test checks this.
- The `version` becomes part of the API. It is only meant for comparing two answers about the same game, not as a
  move number.
- The player token travels in the `CONNECT` frame, inside the WebSocket, not in the URL, so it doesn't appear in
  CloudFront or server logs (ADR 0015). It is never logged.
- Presence is lost when the server restarts. That is fine: the browsers reconnect, connect again with their token,
  and presence is rebuilt.
- A player with two tabs open has two connections; they are online while at least one of them is.
- The frontend needs a STOMP client library and its own reconnect logic: it reconnects after a few seconds and
  catches up with `GET` each time.
- Behind CloudFront, the WebSocket connection uses the existing `/api/*` route. Its origin request policy
  (`AllViewer`) already passes the handshake headers, `Host` and `Origin` on, so the same-site check sees the real
  site; it must stay that way.
