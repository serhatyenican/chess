output "server_public_dns" {
  description = "Public DNS name of the server. CloudFront uses it as the app's origin (#122)."
  value       = aws_instance.server.public_dns
}

output "server_instance_id" {
  description = "Instance id, for Session Manager: aws ssm start-session --target <id>."
  value       = aws_instance.server.id
}
