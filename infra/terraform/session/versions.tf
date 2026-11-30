# The per-session stack (ADR 0013): everything a test session needs, created by deploy.sh and removed by destroy.sh.
# The resources come with the next tasks (#121, #122, #128).
terraform {
  required_version = ">= 1.17"

  required_providers {
    aws = {
      source  = "hashicorp/aws"
      version = "~> 6.74"
    }
  }

  # No backend block: the state stays in this folder, git-ignored (ADR 0013).
}
