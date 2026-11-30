# The React build (frontend/dist), uploaded by deploy.sh (#123). Private: only this stack's CloudFront distribution
# may read it (ADR 0013).
resource "aws_s3_bucket" "frontend" {
  # Bucket names are unique across all of AWS, so the account id makes it ours.
  bucket = "chess-frontend-${data.aws_caller_identity.current.account_id}"
  # destroy.sh removes the bucket with its files.
  force_destroy = true
}

resource "aws_s3_bucket_public_access_block" "frontend" {
  bucket                  = aws_s3_bucket.frontend.id
  block_public_acls       = true
  block_public_policy     = true
  ignore_public_acls      = true
  restrict_public_buckets = true
}

# Origin Access Control: CloudFront signs its requests to the bucket, and the bucket policy below accepts only those.
resource "aws_cloudfront_origin_access_control" "frontend" {
  name                              = "chess-frontend"
  description                       = "CloudFront reads the chess frontend bucket"
  origin_access_control_origin_type = "s3"
  signing_behavior                  = "always"
  signing_protocol                  = "sigv4"
}

resource "aws_s3_bucket_policy" "frontend" {
  bucket = aws_s3_bucket.frontend.id

  policy = jsonencode({
    Version = "2012-10-17"
    Statement = [{
      Sid       = "ReadByThisDistributionOnly"
      Effect    = "Allow"
      Principal = { Service = "cloudfront.amazonaws.com" }
      Action    = "s3:GetObject"
      Resource  = "${aws_s3_bucket.frontend.arn}/*"
      Condition = {
        StringEquals = { "AWS:SourceArn" = aws_cloudfront_distribution.app.arn }
      }
    }]
  })

  depends_on = [aws_s3_bucket_public_access_block.frontend]
}
