# The database password lives as long as the data on the disk (ADR 0014): Postgres keeps the password from its first
# start inside the data, so a new password per session would lock the app out. Created once here, never per session.
resource "random_password" "postgres" {
  length = 32
  # Letters and digits only, so it needs no quoting in the server's .env file. 32 of them are still about 190 bits.
  special = false
}

# The session's boot script reads it from here with the server's role (#121). The value is in this stack's local state
# and in SSM, never in git, the boot script or the session's state.
resource "aws_ssm_parameter" "postgres_password" {
  name        = var.postgres_password_parameter
  description = "Password of the chess app's Postgres user."
  type        = "SecureString"
  value       = random_password.postgres.result
}
