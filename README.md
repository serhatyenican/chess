# Chess

An online chess web app where two players play each other from different devices
(desktop or mobile browser). A learning project focused on modern development
practices and AI-assisted workflows.

> Status: v4, accounts and invites, is released. Next: v5, a bot.
> See the GitHub milestones for the roadmap.

## What v1 can do

One person plays both sides on one board. The server checks every move.

- **New game** starts a game. Its URL is the game's link: opening it again, also after closing the browser, shows
  the game where it was.
- Move by dragging a piece, or by clicking it and then one of the marked squares. A pawn reaching the last rank asks
  for the piece it becomes.
- The page shows whose turn it is, check, the captured pieces with each side's lead in points, and how the game
  ended: checkmate, stalemate, or left.
- **Leave game** ends a game in progress. Its link still shows the final position.

No accounts, no time limit and no mobile layout yet.

## What v2 adds

Two people play each other from their own devices.

- **Play a friend** starts a game and shows its link to send. The friend opens it and clicks **Join game** to play
  the other color; anyone else with the link watches.
- Moves appear on the other screens on their own, and each player sees whether the opponent has the game open.
- **Resign** ends the game, and the opponent wins.
- **Offer draw** asks the opponent, who can accept or decline it, or simply move, which declines it too. The offerer
  can withdraw it until then.
- A test session runs on AWS (see "Run on AWS" below).

From v4, a game is started by inviting a player instead of sending its link, and nobody watches.

## What v3 adds

A friend game can be played against the clock.

- Next to **Play a friend**, a time control: **No limit** (the default), 3 + 2, 5 + 0, 10 + 0, 10 + 5 or 30 + 0.
  "3 + 2" means 3 minutes for each side, plus 2 seconds added after each of its moves. Solo games have no clock.
- White's first move starts Black's clock; from then on, each move stops the mover's clock and starts the
  opponent's. Players and watchers see both clocks count down.
- A player whose time runs out loses, also when nobody has the game open: the server ends the game, and everyone
  watching sees it at once.
- **New game** after a timed game starts one with the same time control.

And on the board:

- The last move is highlighted, so a move that arrives from the opponent is easy to see.
- **Undo** in a solo game takes back the last move, again and again back to the start, also after checkmate or
  stalemate.

## What v4 adds

Players have accounts, and they invite each other by username instead of sending a link.

- **Sign up** with a username (3–20 letters, digits or `_`, not case-sensitive) and a password (at least 8
  characters), **log in** and **log out**. Nothing works without logging in; a game link opened while logged out
  goes to the login page, then back to the game. A login lasts up to 30 days, also across restarts and deploys.
- Your seat in a game belongs to your account, so you can continue a game on another device by logging in there.
- **My games** on the start page lists your games, ongoing ones first, then the finished ones, newest first: the
  opponent (or "Solo"), the time control, the result, and the time for today or else the date. A click opens the game.
- **Invite a player** starts a game against one person: type their username, or pick someone you played before.
  They find it under **Invites** on their start page and **Join** or **Decline** it; while it waits, you can cancel it.
  At the end of a game, **Rematch** invites the same opponent again.
- A game is seen only by its players and the user invited to it; anyone else gets "This game isn't yours".
- **Moves** next to the board lists the game's moves in chess notation, "1. e4 e5 2. Nf3", and marks the last one.
  Clicking a move, the ← and → keys, or the buttons under the list show the board as it was after that move; while
  looking back, no move can be played, and **Back to the game** returns to the current position.
- The games played before v4 were deleted, since they had no accounts. On AWS, the data disk loses them at the first
  v4 deploy.

## Tech stack

- Backend: Java 25, Spring Boot 4 (Spring MVC on virtual threads), Gradle, our own chess engine in pure Java
  (its own Gradle module, `engine/`)
- Database: PostgreSQL with Flyway, via Docker Compose for local development
- API: REST, documented with OpenAPI and Swagger UI (springdoc); WebSockets with STOMP push game changes and presence
- Security: Spring Security with username and password, sessions stored in Postgres by Spring Session JDBC
- Frontend: React, Vite and TypeScript in `frontend/`, with React Router and react-chessboard; its API types are
  generated from the OpenAPI spec
- Tests: JUnit 6, AssertJ and Testcontainers; Vitest and React Testing Library

The reasons behind each choice are in [`docs/adr/`](docs/adr/).

## Run locally

Requirements: JDK 25, Docker, and Node.js in the LTS version from `frontend/.nvmrc`
(a version manager such as [fnm](https://github.com/Schniz/fnm) or nvm picks it up from that file).

1. Configure the database and start it:

   ```bash
   cp .env.example .env          # then set your own password in .env
   docker compose up -d          # starts Postgres
   ```

2. Start the backend, in one terminal:

   ```bash
   ./gradlew bootRun             # the API on http://localhost:8080
   ```

3. Start the frontend, in a second terminal:

   ```bash
   cd frontend
   npm ci                        # installs the exact versions from package-lock.json
   npm run dev                   # serves the app on http://localhost:5173
   ```

4. Open http://localhost:5173, sign up, and click **Play solo**, or invite a player. The frontend's dev server forwards
   `/api` requests to Spring, so the browser only talks to port 5173.
   To play against yourself as two players, sign up a second account in another browser or a private window: the
   login is a cookie, so each of them has its own.

Without Docker Compose and `.env`, `./gradlew bootTestRun` replaces steps 1 and 2: it starts the backend against a
throwaway Testcontainers Postgres (Docker must still be running; games are lost when it stops).

The API documentation is at http://localhost:8080/swagger-ui.html, where you can also try the calls.

### Try the API

Everything except signing up and logging in needs a login (ADR 0019). The login is a session cookie, and every
`POST`, `PATCH` and `DELETE` also needs the CSRF token: the server sends it in the `XSRF-TOKEN` cookie, and the request
sends it back in an `X-XSRF-TOKEN` header.

**In Swagger UI**, call `POST /api/users` (sign up) or `POST /api/session` (log in) under "Try it out". The browser
keeps the cookies, and Swagger UI adds the header by itself, so the other calls work afterwards.

**With curl**, a cookie file keeps the cookies between calls, and the token is read from it before each change. Login
replaces the token, so read it again after logging in:

```bash
jar=$(mktemp)
token() { awk '$6 == "XSRF-TOKEN" { t = $7 } END { print t }' "$jar"; }

curl -s -c "$jar" -b "$jar" localhost:8080/api/session    # 401, but hands out the XSRF-TOKEN cookie
curl -s -c "$jar" -b "$jar" -H "X-XSRF-TOKEN: $(token)" -H 'Content-Type: application/json' \
     -d '{"username": "serhat", "password": "a password"}' localhost:8080/api/users      # sign up, logs in
curl -s -c "$jar" -b "$jar" -H "X-XSRF-TOKEN: $(token)" -X POST localhost:8080/api/games    # start a solo game
curl -s -c "$jar" -b "$jar" -H "X-XSRF-TOKEN: $(token)" -H 'Content-Type: application/json' \
     -d '{"mode": "FRIEND", "opponent": "alice"}' localhost:8080/api/games   # invite alice, who must have signed up
curl -s -c "$jar" -b "$jar" -H "X-XSRF-TOKEN: $(token)" -X DELETE localhost:8080/api/session # log out
```

Later, log in again with the same body sent to `POST /api/session`.

### Run the backend as a Docker image

The `Dockerfile` packages the backend with its Java runtime, the way the server runs it. To try the image locally
instead of step 2, against the Postgres from step 1:

```bash
docker build -t chess .
docker run --rm --env-file .env -e POSTGRES_HOST=host.docker.internal -p 8080:8080 chess
```

Inside the container, `localhost` is the container itself, so `POSTGRES_HOST=host.docker.internal` points the app at
your machine's Postgres. `docker ps` shows the container as `healthy` once `/actuator/health` answers `UP`.
On Apple Silicon this builds an ARM image. The x86 image for the server is built by CI on every push to `main` and
published as `ghcr.io/serhatyenican/chess`, tagged with the commit sha and `latest`.

## AWS setup

From v2 the app can run on AWS for a test session (ADR 0013). This section is done once; running a session comes
with the deploy scripts.

1. Install the tools (macOS):

   ```bash
   brew install awscli
   brew tap hashicorp/tap && brew install hashicorp/tap/terraform   # Homebrew's own formula stops at 1.5
   ```

2. Sign in from the laptop with IAM Identity Center, never with the root user (keep MFA on for root). In the AWS
   console, give your Identity Center user a permission set in the account the app should use, then:

   ```bash
   aws configure sso                 # once: creates a profile for that account and permission set
   export AWS_PROFILE=<profile>      # in every terminal you deploy from, so the account is chosen on purpose
   aws sso login                     # when the sign-in has expired (after a few hours)
   aws sts get-caller-identity       # shows the account you're about to change
   ```

   The credentials are short-lived and stay on the laptop: GitHub has none (ADR 0013).

3. Create the long-lived stack, with the budget alert, in `infra/terraform/account/`:

   ```bash
   cd infra/terraform/account
   cp terraform.tfvars.example terraform.tfvars   # then set your email in terraform.tfvars
   terraform init                                 # downloads the AWS provider into .terraform/
   terraform plan                                 # shows what would be created; changes nothing
   terraform apply                                # creates it, after you type "yes"
   ```

   The budget emails you when this month's spending passes 80% of the limit (default $5), or AWS forecasts the
   month to pass it. It only warns: it never stops anything.

The state files (`terraform.tfstate`) stay in these folders and are git-ignored. They are the only record of what
Terraform created, so don't delete them while resources exist.

## Run on AWS

A test session runs the app on AWS for as long as you need it, then goes away again (ADR 0013). It needs the AWS
setup above, with `AWS_PROFILE` set and a valid sign-in.

1. Deploy, from a clean checkout of a commit on `main` whose CI run has finished (the app image is built there):

   ```bash
   ./infra/deploy.sh
   ```

   It builds the frontend, shows Terraform's plan and waits for your `yes`, uploads the frontend, and waits until the
   app answers. It ends with the address, `https://<id>.cloudfront.net`. Each session gets a new one. Creating the
   session takes about 5 minutes, mostly CloudFront.

2. Play, on any device: open the address in a browser and log in. (From v4 the app needs a login; that it works
   behind CloudFront is still to be checked, in #202.)

3. Remove the session when you're done (Terraform asks for `yes` again, then takes a few minutes):

   ```bash
   ./infra/destroy.sh
   ```

**Cost.** A running session costs about $0.03 per hour (the server, its public IP address and its disk); CloudFront
and S3 stay within AWS's free tier. Between sessions, only the data disk costs money, about $0.10 per month. The
budget from the AWS setup emails you if spending passes $1 in a month.

**What stays between sessions.** The games, on a separate disk (ADR 0014), so a link from an earlier session opens
the same game on the next session's address. `destroy.sh` never touches `infra/terraform/account/`: the budget, the
database password and the data disk stay.

**Checking nothing is left.** In the AWS console of the account, after `destroy.sh`: EC2 shows no running instance,
and Volumes only `chess-data` (1 GiB). CloudFront shows no distribution (a deleted one can stay listed as disabled
for a few minutes). Costs appear in Billing and Cost Management about a day later.

**Deleting the games** is a deliberate step: remove the `lifecycle { prevent_destroy = true }` block in
`infra/terraform/account/disk.tf`, then run `terraform destroy` in `infra/terraform/account/` (which removes the
budget and the password too).

## Tests

- Backend: `./gradlew test`. The tests start their own throwaway Postgres with
  [Testcontainers](https://testcontainers.com), so they only need Docker running, not the `.env` database.
  Slow tests, such as deep perft counts, run with `./gradlew slowTest`.
- Frontend, in `frontend/`: `npm test` for the tests, `npm run lint` for the linter, and `npm run build` for the
  type check and the production build.

## License

[MIT](LICENSE)
