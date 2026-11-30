# Postgres's data disk, which outlives every session (ADR 0014). Each session's server attaches it and mounts it at
# /data. About $0.10 per month for 1 GiB, the only cost between sessions.
resource "aws_ebs_volume" "data" {
  availability_zone = var.availability_zone
  type              = "gp3"
  size              = var.data_disk_gib
  encrypted         = true

  tags = {
    # The session stack finds the disk by this tag.
    Name = "chess-data"
  }

  # Terraform refuses any plan that deletes the disk, even `terraform destroy` here. Deleting the games is a
  # deliberate step: remove this block first.
  lifecycle {
    prevent_destroy = true
  }
}
