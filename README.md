# Chess

Play chess against another person from any browser, on a desktop or a phone. A learning project in modern development
practices and AI-assisted workflows.

| Start page | A game | On a phone |
|---|---|---|
| ![The start page: Play solo, Invite a player, and My games](docs/images/start-desktop.png) | ![A game in progress: the board between the two players' bars, the moves next to it](docs/images/game-desktop.png) | ![A game on a phone: the board at full width, the moves below it](docs/images/game-phone.png) |

## Features

- **Accounts:** sign up with a username and password, and log in; a login lasts up to 30 days, also across deploys.
- **Play solo:** one person moves both sides, and can take back moves with **Undo**.
- **Invite a player** by username, or pick someone you played before. They **Join** or **Decline** it on their start
  page. A game is seen only by its players and the user invited to it.
- **Live:** moves appear on the other screen on their own, and each player sees whether the other has the game open.
- **Clocks:** a friend game can be timed (3 + 2, 5 + 0, 10 + 0, 10 + 5 or 30 + 0). The server keeps the time, and a
  player whose time runs out loses, also when nobody has the game open.
- **Resign**, **offer a draw**, and **Rematch** at the end.
- **The board** highlights the last move and check, and shows the captured pieces and each side's lead in points.
- **Move history:** the moves in chess notation next to the board; click a move, or use ← and →, to see the board as
  it was then.
- **My games** on the start page: ongoing first, then finished, with opponent, time control and result.
- **Light and dark mode** following the device, and a layout that fits a phone.

The server is the authority on the rules: our own chess engine checks every move. What came in which version is in
the [GitHub Releases](https://github.com/serhatyenican/chess/releases).

## Architecture

```mermaid
flowchart LR
  B["Browser<br/>React + TypeScript"] -->|HTTPS| CF["CloudFront"]
  CF -->|the app's files| S3[("S3<br/>React build")]
  CF -->|"/api: REST and STOMP"| APP
  subgraph EC2["EC2 server (Docker Compose)"]
    APP["Spring Boot<br/>Java 25"] --> ENG["engine module<br/>pure Java rules"]
    APP --> DB[("PostgreSQL<br/>Flyway")]
  end
  CI["GitHub Actions<br/>tests on every PR"] -->|pushes app image| GHCR[("GHCR")]
  GHCR -->|"pulled at deploy<br/>(infra/deploy.sh)"| APP
```

- **The browser** loads the React app and talks to Spring through the same CloudFront address: REST for every change
  (start a game, move, resign), and a STOMP WebSocket that pushes each change to both players.
- **Spring Boot** checks the login, the player and the move, stores the game in PostgreSQL, and then pushes it. The
  chess rules live in their own Gradle module, `engine/`, without Spring.
- **On AWS** each test session is created and removed with Terraform; the games outlive a session on a separate disk.
  Locally, Vite serves the React app and forwards `/api` to Spring.
- **Tests:** JUnit for the engine, Testcontainers with a real PostgreSQL for Spring and the database, Vitest and React
  Testing Library for the frontend. GitHub Actions runs them on every pull request and pushes the app image to GHCR.
  Deploys run from a laptop with `infra/deploy.sh`, so GitHub holds no AWS credentials (ADR 0013).

Every significant decision, with its reasons and the options weighed, is an ADR in [`docs/adr/`](docs/adr/).

### One instance only

The app runs as a single Spring Boot instance, and some parts of it only work within one JVM. Behind a load balancer
with several instances:

| Part | With several instances |
|---|---|
| Live updates | **Break.** A change is announced as a Spring event, which only reaches its own JVM, and the in-memory STOMP broker only knows its own WebSocket connections. A player connected to another instance doesn't see the opponent's changes, such as a move, until their page reconnects and loads the game again. |
| Presence | **Breaks.** Who has a game open is counted in memory (`PresenceTracker`), so each instance only sees its own connections, and a player on another instance shows as offline. |
| Ending games on time | **Works, twice over.** `GameTimeoutJob` runs on every instance; optimistic locking turns down the second ending, so a game still ends once. |
| Login and REST | **Work.** Sessions are stored in PostgreSQL (Spring Session JDBC), and every game change is checked against the game's `version`. |

To run several instances, live updates would go through an external broker that every instance relays to (RabbitMQ
or ActiveMQ), or through a channel between instances such as PostgreSQL `LISTEN`/`NOTIFY`. Presence would need a
shared store. [ADR 0016](docs/adr/0016-live-game-updates.md) names this as the point to revisit.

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

## Quick start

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

## Roadmap

Each version has an issue with its goal and scope; the milestones hold its tasks.

- [v6 · Refactoring](https://github.com/serhatyenican/chess/issues/262)
- [v7 · Learning mode](https://github.com/serhatyenican/chess/issues/263)
- [v8 · Play against a bot](https://github.com/serhatyenican/chess/issues/68)
- [v9 · Mobile](https://github.com/serhatyenican/chess/issues/71)

## License

[MIT](LICENSE)
