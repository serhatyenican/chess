variable "region" {
  description = "AWS region of the stack."
  type        = string
  default     = "eu-central-1"
}

variable "alert_email" {
  description = "Where the budget alerts go. Set it in terraform.tfvars (git-ignored), not here."
  type        = string

  validation {
    condition     = can(regex("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$", var.alert_email))
    error_message = "alert_email must be an email address."
  }
}

variable "monthly_budget_usd" {
  description = "Monthly spending limit in US dollars that the alerts refer to."
  type        = number
  default     = 5

  validation {
    condition     = var.monthly_budget_usd > 0
    error_message = "monthly_budget_usd must be more than 0."
  }
}

variable "postgres_password_parameter" {
  description = "Name of the SSM parameter that holds the database password. The session stack uses the same name."
  type        = string
  default     = "/chess/postgres-password"
}

variable "availability_zone" {
  description = "Zone of the data disk. Each session's server starts in it: a disk attaches only in its own zone."
  type        = string
  default     = "eu-central-1a"
}

variable "data_disk_gib" {
  description = "Size of the data disk in GiB."
  type        = number
  default     = 1
}
