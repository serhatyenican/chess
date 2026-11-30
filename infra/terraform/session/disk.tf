# The data disk from the account stack (ADR 0014). This stack only finds and attaches it; it never creates or deletes
# it, so destroy.sh leaves the games alone.
# No most_recent: if two disks ever match (after restoring a snapshot with the same tags, for example), the plan fails
# with "multiple matches" instead of quietly attaching the newest, perhaps empty, one.
data "aws_ebs_volume" "data" {
  filter {
    name   = "tag:Name"
    values = ["chess-data"]
  }

  filter {
    name   = "tag:Project"
    values = ["chess"]
  }
}

# The default subnet in the disk's zone: the server must run there to attach it.
data "aws_subnet" "server" {
  vpc_id            = data.aws_vpc.default.id
  availability_zone = data.aws_ebs_volume.data.availability_zone
  default_for_az    = true
}

locals {
  # How the attached disk appears on the server: on Nitro instances such as t3 an NVMe device, named after the volume
  # id without its dash (never /dev/sdf, and its number isn't guaranteed).
  data_disk_device = "/dev/disk/by-id/nvme-Amazon_Elastic_Block_Store_${replace(data.aws_ebs_volume.data.id, "-", "")}"
}

resource "aws_volume_attachment" "data" {
  device_name = "/dev/sdf"
  volume_id   = data.aws_ebs_volume.data.id
  instance_id = aws_instance.server.id

  # On destroy (and when a new server replaces this one), stop the server before detaching the disk: the shutdown
  # stops Docker and Postgres, so the disk never goes away under a running database.
  stop_instance_before_detaching = true
}
