# 0014. Keep the game data between sessions on a separate EBS disk

- Status: Accepted
- Date: 2026-11-29

## Context
ADR 0013 made the game data on AWS throwaway: `destroy.sh` removes the server together with its disk, so every test
session starts with an empty database. That was the cheapest choice for a first deployment, but it falls short:
- v1 promises that a game can be resumed via its link. On AWS that would hold only until the end of a session.
- From v2 · M2, people play real games with friends. Losing them at every `destroy.sh` makes the database pointless
  outside a single session.

The rest of ADR 0013 stays: a stack per session, created and removed by Terraform, and nothing that costs much
between sessions. Postgres itself doesn't change; the question is only where its files live.

## Options
1. **A separate EBS disk for Postgres's files**, created once in the long-lived Terraform stack
   (`infra/terraform/account/`, next to the budget alert) and attached to each session's server. EBS is AWS's
   network disk: a server attaches it like a plugged-in drive and mounts it as a folder. Costs about $0.10 per month
   for 1 GiB. Postgres writes straight to it, so even a crashed server or a session that isn't ended cleanly loses
   nothing. More to set up: the server must be in the disk's availability zone, and the boot script has to wait for
   the disk, format it only the first time, and mount it.
2. **`pg_dump` to S3 in `destroy.sh`, restored in `deploy.sh`**: nearly free and easy to follow. But the data is safe
   only if `destroy.sh` ran to the end: a server that dies, or a session ended in the AWS console, loses everything
   since the last dump. The restore must also run before the app starts, or Flyway creates an empty schema first.
3. **RDS, always on**: managed backups and updates, and the least work in Terraform. It costs about $15 per month
   whether anyone plays or not, which ends "nothing costs money between sessions".
4. **Stop the server between sessions instead of destroying it**: its disk, and the data on it, stay. About $2 per
   month for the stopped server's 20 GB disk. But the server gets a new address at every start, so CloudFront's
   origin has to be updated each time (or a fixed IP costs about $3.60 per month more), and the per-session stack of
   ADR 0013 becomes a stack that lives forever.

## Decision
Option 1: a gp3 EBS disk of 1 GiB, encrypted, in a fixed availability zone (`eu-central-1a` by default), created in
`infra/terraform/account/` with `prevent_destroy`. The per-session stack finds it by its tag, puts the server in the
same availability zone, and attaches it with `stop_instance_before_detaching`, so the server is shut down before the
disk is detached. The boot script mounts the disk at `/data`, and Postgres keeps its data folder at `/data/postgres`.

The database password lives as long as the data. Postgres reads `POSTGRES_PASSWORD` only when it initializes an
empty data folder and keeps the password inside the data from then on, so a new password per session (as ADR 0013
planned) would lock the app out of the kept data from the second session on. Instead, `infra/terraform/account/`
generates it once with `random_password` and stores it in SSM Parameter Store as a `SecureString` (free, encrypted
with AWS's default key). The session's boot script reads it with the server's instance role, which may read only
that parameter, and writes it to the server's `.env`. So the password is in neither the boot script (which anyone
who can read EC2 settings can see) nor the session's Terraform state: only in `account/`'s local state, in SSM and
on the server.

This supersedes two parts of ADR 0013: the throwaway data, and a database password generated for each session.

## Consequences
- A game can be resumed via its link in any later session, as v1 promises. `destroy.sh` leaves the disk and the
  budget alert, and only the disk costs money (about $0.10 per month).
- The disk is detached only after the server has stopped, so Postgres is stopped before its disk goes away, never
  the other way round. Destroying a session takes a little longer because of it.
- Docker gives a container 10 seconds after the stop signal before it kills it, so `compose.prod.yml` gives Postgres
  a longer grace period (`stop_grace_period`). If Postgres is killed anyway, its write-ahead log brings the data back
  to the last committed transaction at the next start: an unclean stop costs a slower start, not games.
- The server is tied to the disk's availability zone. If that zone has no `t3.small` capacity, a session can't start
  there until the disk is moved (via a snapshot).
- The disk is the only copy of the data. EBS keeps it redundant within its availability zone, but that isn't a
  backup: a mistake that deletes data, or deleting the disk, loses it. Regular snapshots (a few cents per month)
  can come later if the games become worth that.
- The Postgres major version is now tied to the data on the disk. `postgres:17-alpine` can take patch updates, but
  moving to Postgres 18 needs a dump and restore, not just a new image tag.
- Flyway migrations now run against real data from earlier sessions. Merged migrations were already never edited;
  from now on a broken migration would also break the stored games, so new ones should be tried locally on a copy
  of real data when they change existing rows.
- Deleting the data is a deliberate step: remove `prevent_destroy`, then run `terraform destroy` in
  `infra/terraform/account/`. The README's "Run on AWS" section describes it (#123).
- Changing the database password now means changing it inside Postgres too (`ALTER ROLE`), not only in SSM.
- Moving to RDS later (see ADR 0013) stays possible: dump the database from the disk and restore it into RDS.
