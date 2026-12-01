# 0019. Accounts with username and password, logged in by a session cookie stored in Postgres

- Status: Accepted
- Date: 2026-12-01

## Context
Until v3 nobody has an account. A game is joined through its link, and a player proves their seat with a secret token
kept in the browser's local storage (ADR 0015). Losing that storage loses the seat, nobody can find their games again
from another device, and there is no way to play "a friend" rather than "whoever has the link". v4 (#70) adds
accounts and friends. This ADR records how people sign up, log in and stay logged in. How an account takes over the
seat in a game is part of v4 · M2 and gets its own ADR, which replaces ADR 0015. Until then, the player tokens stay as
they are.

The requirements, agreed on 2026-12-01:
- **Sign up and log in with a username and a password.** Username 3–20 characters (letters, digits, `_`), unique and
  not case-sensitive (`Serhat` and `serhat` are the same account). Password at least 8 characters. No email, no
  password reset. Log out.
- **Stay logged in**, also across a restart or a deploy of the server.
- **Everything needs login**: solo games, friend games and watching, over REST and STOMP. Only signing up and logging
  in are open. Opening a game link while logged out goes to the login page, then back to the game.

Constraints from earlier decisions:
- The frontend is a single-page React app that talks JSON to `/api` (ADR 0006, 0010). Errors are `ProblemDetail`s.
- Page and API come from the same address: the Vite proxy locally, CloudFront on AWS (ADR 0013). CloudFront calls the
  server over plain HTTP and passes every header and cookie on to `/api` (origin request policy "AllViewer").
- Live updates come over STOMP at `/api/ws` (ADR 0016).
- One server instance, with Postgres on a disk that outlives a test session (ADR 0013, 0014).

## Options
Who checks the password:
1. **Our own username and password**: the account lives in our database, works locally and on AWS without any
   outside service, and is a good way to learn how logins are built. We have to store passwords safely.
2. **Log in with GitHub or Google** (OAuth2, #195): no passwords on our side, but every person needs such an account,
   and the provider needs a fixed callback address, which the test sessions don't have yet (each one gets a new
   CloudFront address, #196). It can be added next to option 1 later.

How passwords are stored:
1. **A fast hash** (SHA-256), as for the player tokens: fine for 32 random bytes, but people choose guessable
   passwords, and a fast hash lets a leaked database be tried with billions of guesses per second.
2. **bcrypt**: deliberately slow (about 100 ms per check at the default strength) and salted, so every guess costs
   time and the same password gives a different hash for each user. Spring Security's default.

How the browser stays logged in:
1. **A JWT** (a signed token holding the user) kept by the frontend and sent as a header: the server keeps no session,
   and no CSRF protection is needed. But JavaScript can read it (XSS steals it, as with the player tokens), and a JWT
   can't be revoked before it expires, so logging out only forgets it in the browser. Revoking needs a list of
   blocked tokens, which brings back the stored state it was meant to avoid.
2. **A session cookie**: the server keeps a session, the browser holds only its random id in an `HttpOnly` cookie that
   JavaScript can't read. Logging out deletes the session, which ends it everywhere at once. Because the browser sends
   the cookie by itself, requests need CSRF protection (see below).

Where sessions live:
1. **In the server's memory** (the servlet container's default): nothing to set up, but every restart or deploy logs
   everyone out.
2. **In Postgres** (Spring Session JDBC): a session is a row, so it survives restarts and deploys, and it's already
   on the data disk. Every request reads its session row: a cheap primary-key lookup at our size.
3. **In Redis**: the usual choice for many servers, but one more container to run, for no gain with one server.

How the frontend logs in:
1. **Spring Security's form login**: a built-in HTML page that answers with redirects. It doesn't fit a React app
   that expects JSON and `ProblemDetail`s.
2. **Our own JSON endpoints** that call Spring Security's `AuthenticationManager` and store the result in the session:
   a little more code, but the API stays consistent and is documented by springdoc like the rest.

What a request without login gets:
1. **A redirect to a login page** (Spring Security's default for browsers): a `fetch` would silently follow it and
   receive HTML.
2. **401 as a `ProblemDetail`**: the React app sees it and shows its own login page.

What needs login:
1. **Only playing**, watching stays open to anyone with the link: friends can watch without signing up, but every
   endpoint needs two modes, and the open part has to be secured separately.
2. **Everything**, except signing up and logging in: one simple rule for REST and STOMP, and later features (who is
   watching, a list of your games) can always rely on knowing the user. Someone who gets a link must sign up first.

## Decision

**Accounts:** Spring Security (`spring-boot-starter-security`) and a new `users` table:

| Column | Meaning |
| --- | --- |
| `id` | UUID, as for games |
| `username` | as typed at sign-up, shown to others; a unique index on `lower(username)` makes `Serhat` and `serhat` one account |
| `password_hash` | bcrypt, written by Spring's `DelegatingPasswordEncoder`, so the hash starts with `{bcrypt}` and the algorithm can be changed later without breaking old hashes |
| `created_at` | when the account was made |

Usernames match `[A-Za-z0-9_]{3,20}`. Passwords are 8 characters or more and at most 72 bytes (UTF-8), because
bcrypt ignores everything after 72 bytes and Spring's encoder refuses longer input.

**Endpoints**, as resources (ADR 0010):

| Request | Meaning | Answer |
| --- | --- | --- |
| `POST /api/users` `{username, password}` | sign up, and log in at once | 201 with `{id, username}`; 409 if the username is taken; 400 if it or the password breaks the rules |
| `POST /api/session` `{username, password}` | log in | 200 with `{id, username}`; 401 "Wrong username or password", the same whether the name exists or not |
| `GET /api/session` | who am I | 200 with `{id, username}`; 401 if nobody is logged in |
| `DELETE /api/session` | log out | 204; the session row is deleted |

On login the session gets a new id, so an id someone planted in the browser before login is useless afterwards
(session fixation), and the CSRF token is replaced. Spring Security does this, and saves the login in the session, by
itself only for its form login. Our own endpoint has to do it: after a successful `authenticate(...)` it calls a
`SessionAuthenticationStrategy` (session fixation plus `CsrfAuthenticationStrategy`) and saves the `SecurityContext`
with `HttpSessionSecurityContextRepository`. Without that last step, the next request would be anonymous again.

**Session cookie:** `HttpOnly`, `SameSite=Lax`, and `Secure` whenever the request came over HTTPS. On AWS, CloudFront
already tells Spring that with its `Forwarded: proto=https` header (#122), so no extra setting is expected (checked when
building). Sessions are stored by Spring Session JDBC; their tables come from our own Flyway migration (a copy of
Spring Session's Postgres script), not from Spring Session itself, so Flyway stays the only thing that changes the
schema. A session ends after **30 days without a request**, and the cookie is kept by the browser for 30 days, so
closing the browser doesn't log out. The cookie's lifetime doesn't slide like the session's: Spring Session writes the
cookie only when the session is created or its id changes, so the browser drops it 30 days after logging in. In
practice, everyone is logged out 30 days after logging in at the latest.

**CSRF protection**, Spring Security's setup for single-page apps: the server sends a random token in a cookie
`XSRF-TOKEN` that our JavaScript *can* read, and our `fetch` code copies it into an `X-XSRF-TOKEN` header on every
`POST`, `PATCH` and `DELETE`. Another site can make the browser send our cookies, but it can't read them, so it can't
add the header. A missing or wrong token answers 403 as a `ProblemDetail`. Signing up and logging in are protected
too, so another site can't log you into an account of its choosing. The frontend's first request, `GET /api/session`,
also gives it the cookie, and the token changes on login, so the code reads the cookie for every request instead of
keeping it.

**Everything behind login.** Only `POST /api/users`, `POST /api/session`, `GET /api/session`, the health check
(`/actuator/health`, used by the deploy and Docker) and the OpenAPI spec and Swagger UI (`npm run api:types` reads the
spec; it describes the API, nothing secret) are open. Every other request without a valid session answers **401** as
a `ProblemDetail`, never a redirect. The frontend shows its login page on a 401 and returns to the page it came from
after logging in.

**STOMP behind login.** The WebSocket handshake at `/api/ws` is an ordinary HTTP request, so it carries the session
cookie and is refused without login. Whether the `CONNECT` frame also carries the CSRF token is settled when building
it (#199 or #201). Two ways:
1. **Spring Security's message security** (`@EnableWebSocketSecurity`): it requires the token in `CONNECT` and can
   check each STOMP message. We don't need that check: browsers only subscribe, moves go over REST.
2. **Only a login check on the handshake**, no token in `CONNECT`: simpler, and a cross-site handshake is already
   blocked twice. `addEndpoint(...)` accepts only our own origin by default (we don't call `setAllowedOrigins`), and a
   `SameSite=Lax` cookie isn't sent on a cross-site WebSocket handshake.

**Not in v4:** a limit on login attempts (against guessing passwords), changing the password, deleting an account,
email and password reset, and log in with GitHub or Google (#195).

## Consequences
- The frontend gets a login and a sign-up page, checks `GET /api/session` when it starts, and adds the
  `X-XSRF-TOKEN` header in one place, the code that sends API requests (and STOMP's `CONNECT`, if message security is
  chosen).
- Every test of a protected endpoint needs a logged-in user (Spring Security's test support, such as `@WithMockUser`
  or a session from a real login), and state-changing requests in tests need a CSRF token.
- A leaked database leaks no passwords that work, only bcrypt hashes, and its session rows let someone log in until
  they expire or the user logs out. Passwords and session ids must never be logged.
- Login requests take about 100 ms of CPU for bcrypt, on purpose. Without a limit on attempts, someone can try
  passwords at that pace; the minimum length and bcrypt's cost are the only defense until a limit is added.
- Signing up tells whether a username is taken. That is unavoidable for choosing a name, and usernames are shown to
  others anyway; logging in doesn't tell.
- A STOMP connection that is already open keeps receiving updates after its session ends, until it reconnects. It can
  only read, since moves go over REST, so this is accepted.
- Spring Session JDBC deletes expired sessions with its own scheduled task (every minute by default). Tests that
  don't want it running can turn it off, like our own jobs.
- The player tokens of ADR 0015 still decide who moves until v4 · M2. Then a seat belongs to an account, the
  existing games are deleted, and ADR 0020 (#203) replaces ADR 0015.
- Logging in with GitHub or Google can be added later as a second way to get the same session, once the test sessions
  have a fixed address.
