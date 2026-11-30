variable "region" {
  description = "AWS region of the stack."
  type        = string
  default     = "eu-central-1"
}

variable "instance_type" {
  description = "EC2 instance type of the server. x86, like the app's image (ADR 0013)."
  type        = string
  default     = "t3.small"
}

variable "image_tag" {
  description = "Tag of ghcr.io/serhatyenican/chess to run: a commit sha or latest. Changing it replaces the server."
  type        = string
  default     = "latest"
}

variable "compose_version" {
  description = "Docker Compose plugin version installed on the server (Amazon Linux doesn't package it)."
  type        = string
  default     = "5.8.1"
}

# Raise together with compose_version: the release's docker-compose-linux-x86_64.sha256 file, checked against the
# digest GitHub shows for that asset (gh api repos/docker/compose/releases/tags/v<version>).
variable "compose_sha256" {
  description = "SHA-256 of docker-compose-linux-x86_64 for compose_version. The boot script refuses any other binary."
  type        = string
  default     = "cf2713394ca63900da5d00e0be12045634cea93a504e1ab2f2ae24eed7f2d359"

  validation {
    condition     = can(regex("^[0-9a-f]{64}$", var.compose_sha256))
    error_message = "compose_sha256 must be 64 lowercase hex characters."
  }
}

variable "postgres_password_parameter" {
  description = "Name of the SSM parameter with the database password, created by the account stack."
  type        = string
  default     = "/chess/postgres-password"
}
