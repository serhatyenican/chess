output "postgres_password_parameter" {
  description = "Name of the SSM parameter with the database password (not the password)."
  value       = aws_ssm_parameter.postgres_password.name
}
