#!/usr/bin/env bash
# Brings up a test session on AWS (ADR 0013): the server, the bucket and CloudFront from infra/terraform/session/,
# running the app image built from the current commit, and the frontend built from the same commit.
# Needs the AWS setup from the README (the account stack applied, AWS_PROFILE set, signed in). Remove it all again
# with infra/destroy.sh; the games stay on the data disk (ADR 0014).
set -euo pipefail

repo=$(cd "$(dirname "$0")/.." && pwd)
stack="$repo/infra/terraform/session"
image_repo="serhatyenican/chess"

fail() {
  echo "deploy: $*" >&2
  exit 1
}

# Asks GHCR whether the app image for a commit exists, without Docker: an anonymous pull token, then a HEAD request
# for the image's manifest (the image is public).
image_exists() {
  local token
  token=$(curl -fsS "https://ghcr.io/token?scope=repository:$image_repo:pull" | sed -E 's/.*"token":"([^"]+)".*/\1/')
  curl -fsS -o /dev/null -I \
    -H "Authorization: Bearer $token" \
    -H "Accept: application/vnd.oci.image.index.v1+json, application/vnd.oci.image.manifest.v1+json" \
    "https://ghcr.io/v2/$image_repo/manifests/$1"
}

echo "== Checks"
for tool in aws terraform npm git curl; do
  command -v "$tool" >/dev/null || fail "$tool isn't installed (see the README, AWS setup)"
done

account=$(aws sts get-caller-identity --query Account --output text 2>/dev/null) ||
  fail "not signed in to AWS: set AWS_PROFILE and run aws sso login"
echo "AWS account $account (profile ${AWS_PROFILE:-default})"

cd "$repo"
[ -z "$(git status --porcelain)" ] || fail "the working tree has uncommitted changes: commit or stash them first"
git fetch --quiet origin main
git merge-base --is-ancestor HEAD origin/main ||
  fail "HEAD isn't on origin/main: only commits on main have an app image"
sha=$(git rev-parse HEAD)
image_exists "$sha" ||
  fail "no image ghcr.io/$image_repo:$sha yet: wait for CI on main to finish (Docker image job)"
echo "Commit $sha, image ghcr.io/$image_repo:$sha"

echo "== Building the frontend"
(cd frontend && npm ci --no-audit --no-fund && npm run build)

echo "== Creating the session (Terraform asks before it changes anything)"
terraform -chdir="$stack" init -input=false >/dev/null

# From here on, a failure (a half-finished apply, the upload, the wait, Ctrl-C) can leave a session running. Say so
# on exit, but only if Terraform's state shows resources: answering "no" to the plan creates nothing.
# shellcheck disable=SC2329 # called by the trap below, which ShellCheck doesn't follow
warn_if_running() {
  if [ -n "$(terraform -chdir="$stack" state list 2>/dev/null)" ]; then
    echo "deploy: the session is still running and costs money: fix the problem and run infra/deploy.sh again," \
      "or remove it with infra/destroy.sh" >&2
  fi
}
trap warn_if_running EXIT

terraform -chdir="$stack" apply -var "image_tag=$sha"

url=$(terraform -chdir="$stack" output -raw app_url)
bucket=$(terraform -chdir="$stack" output -raw frontend_bucket)
distribution=$(terraform -chdir="$stack" output -raw distribution_id)

echo "== Uploading the frontend"
# Hashed build files never change under their name, so browsers may keep them for a year. index.html and the other
# unhashed files are checked on every visit, so a returning player gets the new build. No --delete: a tab still open
# from before keeps finding its old files.
aws s3 sync frontend/dist/assets "s3://$bucket/assets" --only-show-errors \
  --cache-control "public,max-age=31536000,immutable"
aws s3 sync frontend/dist "s3://$bucket" --only-show-errors --exclude "assets/*" --cache-control "no-cache"
# CloudFront may still hold the previous unhashed files from an earlier deploy in this session.
aws cloudfront create-invalidation --distribution-id "$distribution" --paths "/*" >/dev/null

echo "== Waiting for the app (the server needs a few minutes to start)"
for _ in $(seq 1 60); do
  if curl -fsS -m 5 "$url/actuator/health" >/dev/null 2>&1; then
    echo
    echo "Ready: $url"
    echo "Remove the session with infra/destroy.sh when you're done."
    trap - EXIT
    exit 0
  fi
  sleep 10
done
fail "the app didn't answer within 10 minutes at $url/actuator/health (boot log on the server:
  aws ssm start-session --target $(terraform -chdir="$stack" output -raw server_instance_id), then
  sudo cat /var/log/chess-boot.log)"
