# 0013. Host test sessions on AWS: one EC2 server with Docker Compose, the frontend on S3 and CloudFront

- Status: Accepted; the throwaway game data and the per-session database password are replaced by
  [0014](0014-keep-game-data-between-sessions.md)
- Date: 2026-11-29

## Context
v1 runs only on a laptop. In v2 two people play from different devices, often a phone, so the server must be
reachable from the internet, over HTTPS (phones and browsers expect it, and some browser features, such as copying
a link to the clipboard, work only on secure pages). The app is a learning project with no users yet: it runs for
a test session of an hour or two and is then switched off. What matters:
- **Cost**: close to nothing while nothing runs, a few cents per hour while it does.
- **Fits the app as it is**: a Spring Boot app with a PostgreSQL database (ADR 0005), and from v2 · M3 long-lived
  WebSocket connections with STOMP (ADR 0003). The server keeps the STOMP subscriptions in memory.
- **Learning**: real AWS building blocks and infrastructure as code, without running a platform.
- **No changes to the frontend**: it calls `/api/...` on its own address, as it does through the Vite proxy locally.

## Options
Where the app runs:
1. **One EC2 server running the app and Postgres with Docker Compose**: the same containers as locally, one machine
   to understand, and cheap (one small instance). One server is a single point of failure, and we patch and
   restart it ourselves, which doesn't matter for a server that lives an hour.
2. **ECS on Fargate with RDS**: containers without managing a machine, and a managed database. Needs a load balancer
   in front (roughly another instance's worth per hour), more resources to set up (cluster, task definitions,
   target groups, subnets), and RDS takes 5 to 10 minutes to create and to delete, which adds up for a stack that is
   created per session.
3. **ECS on EC2**: ECS's deployment model on our own instance. All of option 2's ECS setup, plus the instance to
   manage, for a single container we can start with Compose.
4. **Lambda with API Gateway**: pay per request, nothing to run. It doesn't fit the app: a Lambda runs per request
   and can't keep a connection open, so it can't hold STOMP subscriptions in memory. WebSockets via API Gateway
   would need a different design (connection ids stored in a database, a function per message), and Spring Boot's
   start-up time makes cold starts slow.

Where the data lives:
1. **Postgres in Docker on the same server**: no extra cost, the same image as locally. The data lives on the
   server's disk and is gone when the server is removed.
2. **RDS for PostgreSQL**: backups, updates and a disk that outlives the server, but it costs per hour on top of the
   server and is slow to create and delete.
3. **DynamoDB**: serverless and nearly free at this size, but it is not relational: the JPA entities, Flyway
   migrations, optimistic locking (ADR 0011) and Testcontainers tests would all have to be replaced.

## Decision
One EC2 instance (`t3.small`, Amazon Linux 2023, in the default VPC of `eu-central-1`) runs the app and Postgres
with Docker Compose (`infra/compose.prod.yml`). The React build lives in a private S3 bucket. One CloudFront
distribution in front of both gives a single HTTPS address (`*.cloudfront.net`): `/api/*` and the API docs go to
the server, everything else to S3. The data is throwaway: a test session starts with an empty database.

Also part of the decision:
- **Terraform, with local state.** All AWS resources are described in `infra/terraform/`, so one `terraform apply`
  creates the stack and one `terraform destroy` removes it. The state file stays on the laptop (git-ignored): only
  one person deploys, so a remote state bucket with locking would be one more thing to set up and pay for. The
  budget alert lives in a separate folder (`infra/terraform/account/`) so destroying a session doesn't remove it.
- **A stack per session.** `infra/deploy.sh` builds the frontend, applies Terraform and uploads the build;
  `infra/destroy.sh` removes everything that costs money. Nothing runs between sessions.
- **Images on GHCR.** CI builds the app's Docker image and pushes it to GitHub's container registry on every merge
  to `main`. GHCR is free for public repos and keeps the images when the AWS stack is gone, unlike ECR, which would
  be destroyed with it or be the one resource left behind.
- **No AWS credentials in GitHub.** CI only pushes the image; deploying runs from the laptop with the developer's
  own AWS sign-in. No access keys are stored as GitHub secrets, so a leaked workflow or a malicious dependency in CI
  can't reach the AWS account. Deploying from CI (with OIDC instead of stored keys) can come later if it's needed.
- **`t3.small` (x86) instead of ARM (`t4g.small`).** ARM instances are about 20% cheaper per hour, and GitHub's
  free ARM runners could build the image natively. But the image would then have to be built for both
  architectures (a laptop with Apple Silicon builds ARM, CI's default runner x86), or CI would need a second job,
  and at a few hours of use per month the saving is a few cents. One architecture and one CI job keep it simple.
  2 GB of memory fits the JVM and Postgres side by side; the 1 GB of a `t3.micro` would be tight.
- **The server is reachable only through CloudFront.** Its security group opens port 8080 only to AWS's managed
  CloudFront prefix list, and no SSH port: debugging uses Systems Manager Session Manager. The browser always talks
  HTTPS to CloudFront, and the app needs no certificate of its own. The second leg, from CloudFront to the server,
  is plain HTTP over the internet: encrypting it would need a certificate on the server, which its
  `*.compute.amazonaws.com` name can't easily get. That is acceptable for throwaway test sessions without accounts;
  decide again when accounts and login tokens arrive (a custom domain with a certificate on the server).
- **The database password is generated by Terraform** (`random_password`) and written to the server's `.env`, the
  same variable names as locally (ADR 0008). It is in the Terraform state, which is one more reason the state stays
  local and out of git.

## Consequences
- Running the app on AWS is two commands, and costs only while a session runs. The rough cost per hour goes into
  the README's "Run on AWS" section, and an AWS budget alert warns if something was left running.
- Games don't survive a destroy. That is fine while there are no accounts and every session is a test.
- One instance means downtime during a deploy and no scaling. Neither matters for a few test players.
- WebSockets (v2 · M3) work through CloudFront, which passes WebSocket connections through, but only on paths routed
  to the server: the STOMP endpoint either lives under `/api/` (for example `/api/ws`) or gets its own CloudFront
  behavior. With one server all STOMP subscriptions are in one place; more than one server would need a shared
  message broker.
- The frontend stays unchanged, because the browser sees one address for the page and the API, as with the Vite
  proxy locally.
- The API docs stay on in this setup (the question left open by ADR 0012): CloudFront forwards `/v3/api-docs` and
  `/swagger-ui`, which show nothing a visitor can't already see. Decide again when accounts arrive.
- Moving to RDS, when data must outlive a session: add an `aws_db_instance` (and a subnet group and a security group
  that admits only the server) to Terraform, point `POSTGRES_HOST` at its address, and remove the `postgres` service
  from `compose.prod.yml`. The app needs no change, since it already reads its database from the environment. The
  RDS instance would then probably move out of the per-session stack, so the data survives a destroy, and its cost
  would run all the time.
- A custom domain, ECS or a second server can be added later on top of the same Terraform, each in a new ADR.
