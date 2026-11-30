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
  description = "Docker Compose plugin version installed on the server (Amazon Linux doesn't package it). Raise by hand."
  type        = string
  default     = "5.8.1"
}

variable "postgres_password_parameter" {
  description = "Name of the SSM parameter with the database password, created by the account stack."
  type        = string
  default     = "/chess/postgres-password"
}
