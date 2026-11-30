output "postgres_password_parameter" {
  description = "Name of the SSM parameter with the database password (not the password)."
  value       = aws_ssm_parameter.postgres_password.name
}

output "data_disk_id" {
  description = "Volume id of the data disk."
  value       = aws_ebs_volume.data.id
}

output "data_disk_availability_zone" {
  description = "Zone of the data disk, where each session's server runs."
  value       = aws_ebs_volume.data.availability_zone
}
