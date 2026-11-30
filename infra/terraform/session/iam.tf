data "aws_caller_identity" "current" {}

# The server's own AWS identity. Programs on it get short-lived credentials for this role from the instance metadata,
# so no keys are stored on the server.
resource "aws_iam_role" "server" {
  name = "chess-server"

  assume_role_policy = jsonencode({
    Version = "2012-10-17"
    Statement = [{
      Effect    = "Allow"
      Principal = { Service = "ec2.amazonaws.com" }
      Action    = "sts:AssumeRole"
    }]
  })
}

# Lets Systems Manager reach the server: Session Manager shells and port forwarding, instead of SSH.
resource "aws_iam_role_policy_attachment" "ssm_core" {
  role       = aws_iam_role.server.name
  policy_arn = "arn:aws:iam::aws:policy/AmazonSSMManagedInstanceCore"
}

# Reading the database password, and nothing else. The ARN is built from the name: reading the parameter with a data
# source would copy the password into this stack's state.
resource "aws_iam_role_policy" "read_postgres_password" {
  name = "read-postgres-password"
  role = aws_iam_role.server.id

  policy = jsonencode({
    Version = "2012-10-17"
    Statement = [{
      Effect   = "Allow"
      Action   = "ssm:GetParameter"
      Resource = "arn:aws:ssm:${var.region}:${data.aws_caller_identity.current.account_id}:parameter${var.postgres_password_parameter}"
    }]
  })
}

resource "aws_iam_instance_profile" "server" {
  name = "chess-server"
  role = aws_iam_role.server.name
}
