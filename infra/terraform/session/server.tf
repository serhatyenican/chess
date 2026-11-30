# The newest Amazon Linux 2023 image for x86, from AWS's public pointer: no image id to update by hand. Each new
# session gets the image with the latest patches. insecure_value: the pointer is public, so plans may show it.
data "aws_ssm_parameter" "al2023" {
  name = "/aws/service/ami-amazon-linux-latest/al2023-ami-kernel-default-x86_64"
}

# One server runs the app and Postgres with Docker Compose (ADR 0013).
resource "aws_instance" "server" {
  ami                         = data.aws_ssm_parameter.al2023.insecure_value
  instance_type               = var.instance_type
  subnet_id                   = data.aws_subnet.server.id
  vpc_security_group_ids      = [aws_security_group.server.id]
  iam_instance_profile        = aws_iam_instance_profile.server.name
  associate_public_ip_address = true

  root_block_device {
    volume_type = "gp3"
    volume_size = 20
    encrypted   = true
  }

  # Only IMDSv2: the metadata endpoint, which hands out the role's credentials, needs a session token, and one network
  # hop keeps it out of reach of the containers.
  metadata_options {
    http_tokens                 = "required"
    http_put_response_hop_limit = 1
  }

  # The boot script runs only on the first boot, so a change to it (a new image_tag, for example) replaces the server
  # instead of quietly changing a script that never runs again.
  user_data_replace_on_change = true
  user_data = templatefile("${path.module}/user_data.sh.tftpl", {
    region                      = var.region
    image_tag                   = var.image_tag
    compose_version             = var.compose_version
    compose_sha256              = var.compose_sha256
    postgres_password_parameter = var.postgres_password_parameter
    data_disk_device            = local.data_disk_device
    compose_file                = file("${path.module}/../../compose.prod.yml")
  })

  tags = {
    Name = "chess-server"
  }

  # The role must be able to read the password before the boot script asks for it.
  depends_on = [aws_iam_role_policy.read_postgres_password]
}
