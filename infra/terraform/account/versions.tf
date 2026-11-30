# The long-lived stack (ADR 0013, 0014): what must outlive a test session. `destroy.sh` never touches this folder.
terraform {
  required_version = ">= 1.17"

  required_providers {
    aws = {
      source  = "hashicorp/aws"
      version = "~> 6.74"
    }
    random = {
      source  = "hashicorp/random"
      version = "~> 3.9"
    }
  }

  # No backend block: the state stays in this folder, git-ignored (ADR 0013).
}
