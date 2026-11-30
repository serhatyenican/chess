# The default VPC that every AWS account has in each region: enough for one server (ADR 0013).
data "aws_vpc" "default" {
  default = true
}

# AWS's list of the addresses CloudFront uses to reach origins, kept up to date by AWS.
data "aws_ec2_managed_prefix_list" "cloudfront" {
  name = "com.amazonaws.global.cloudfront.origin-facing"
}

resource "aws_security_group" "server" {
  name        = "chess-server"
  description = "The chess server: the app only from CloudFront, no SSH"
  vpc_id      = data.aws_vpc.default.id
}

# The only way in: the app's port, and only from CloudFront, so every visitor goes through HTTPS (ADR 0013).
# No SSH rule: a shell is opened through Systems Manager instead.
resource "aws_vpc_security_group_ingress_rule" "app_from_cloudfront" {
  security_group_id = aws_security_group.server.id
  description       = "App from CloudFront"
  ip_protocol       = "tcp"
  from_port         = 8080
  to_port           = 8080
  prefix_list_id    = data.aws_ec2_managed_prefix_list.cloudfront.id
}

# Out to anywhere: the server pulls packages and the app image, and talks to Systems Manager.
resource "aws_vpc_security_group_egress_rule" "all_out" {
  security_group_id = aws_security_group.server.id
  description       = "All outbound"
  ip_protocol       = "-1"
  cidr_ipv4         = "0.0.0.0/0"
}
