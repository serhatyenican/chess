#!/usr/bin/env bash
# Removes the test session that infra/deploy.sh created: everything in infra/terraform/session/. The long-lived stack
# in infra/terraform/account/ stays: the budget alert, the database password and the data disk with the games
# (ADR 0014).
set -euo pipefail

repo=$(cd "$(dirname "$0")/.." && pwd)
stack="$repo/infra/terraform/session"

fail() {
  echo "destroy: $*" >&2
  exit 1
}

for tool in aws terraform; do
  command -v "$tool" >/dev/null || fail "$tool isn't installed (see the README, AWS setup)"
done

account=$(aws sts get-caller-identity --query Account --output text 2>/dev/null) ||
  fail "not signed in to AWS: set AWS_PROFILE and run aws sso login"
echo "AWS account $account (profile ${AWS_PROFILE:-default})"

echo "== Removing the session (Terraform asks before it changes anything)"
terraform -chdir="$stack" init -input=false >/dev/null
terraform -chdir="$stack" destroy

if [ -n "$(terraform -chdir="$stack" state list)" ]; then
  fail "some resources are still in the state: run infra/destroy.sh again"
fi
echo
echo "Session removed. Still in the account: the budget, the password and the data disk (infra/terraform/account/)."
