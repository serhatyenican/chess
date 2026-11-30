# Credentials come from the AWS CLI's sign-in (`aws sso login`), chosen with AWS_PROFILE; never from this code.
provider "aws" {
  region = var.region

  # Every resource of this stack gets these tags, so it can be found in the console and in the bill.
  default_tags {
    tags = {
      Project = "chess"
      Stack   = "account"
    }
  }
}
