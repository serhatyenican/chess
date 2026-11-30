output "server_public_dns" {
  description = "Public DNS name of the server. CloudFront uses it as the app's origin (#122)."
  value       = aws_instance.server.public_dns
}

output "server_instance_id" {
  description = "Instance id, for Session Manager: aws ssm start-session --target <id>."
  value       = aws_instance.server.id
}

output "app_url" {
  description = "The app's HTTPS address."
  value       = "https://${aws_cloudfront_distribution.app.domain_name}"
}

output "frontend_bucket" {
  description = "Bucket for the React build: deploy.sh syncs frontend/dist here (#123)."
  value       = aws_s3_bucket.frontend.id
}

output "distribution_id" {
  description = "CloudFront distribution id, for the cache invalidation after an upload (#123)."
  value       = aws_cloudfront_distribution.app.id
}
