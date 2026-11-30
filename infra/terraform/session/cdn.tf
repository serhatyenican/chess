# One HTTPS address for the page and the API, as the Vite proxy does locally (ADR 0013): the browser keeps calling
# /api/... on the address it loaded the page from, so the frontend doesn't change.

# AWS's managed policies. Caching: hashed build files may be cached long (index.html is refreshed by an invalidation
# in deploy.sh); the API is never cached. AllViewer passes every header (Host included), cookie and query string on.
data "aws_cloudfront_cache_policy" "caching_optimized" {
  name = "Managed-CachingOptimized"
}

data "aws_cloudfront_cache_policy" "caching_disabled" {
  name = "Managed-CachingDisabled"
}

data "aws_cloudfront_origin_request_policy" "all_viewer" {
  name = "Managed-AllViewer"
}

resource "aws_cloudfront_function" "spa_routes" {
  name    = "chess-spa-routes"
  runtime = "cloudfront-js-2.0"
  comment = "Send page addresses without a file extension to index.html"
  publish = true
  code    = file("${path.module}/functions/spa_routes.js")
}

locals {
  frontend_origin = "frontend"
  app_origin      = "app"
  # Everything the server answers. /api/* also covers the WebSocket endpoint of v2 · M3 (/api/ws, ADR 0013).
  app_paths = ["/api/*", "/v3/api-docs*", "/swagger-ui*", "/actuator/health"]
}

resource "aws_cloudfront_distribution" "app" {
  enabled             = true
  comment             = "chess"
  is_ipv6_enabled     = true
  default_root_object = "index.html"
  # Edge locations in Europe and North America only: the cheapest price class.
  price_class = "PriceClass_100"

  origin {
    origin_id                = local.frontend_origin
    domain_name              = aws_s3_bucket.frontend.bucket_regional_domain_name
    origin_access_control_id = aws_cloudfront_origin_access_control.frontend.id
  }

  origin {
    origin_id   = local.app_origin
    domain_name = aws_instance.server.public_dns

    # Plain HTTP to the server on 8080, which only CloudFront may reach (ADR 0013).
    custom_origin_config {
      http_port              = 8080
      https_port             = 443
      origin_protocol_policy = "http-only"
      origin_ssl_protocols   = ["TLSv1.2"]
    }

    # Tells Spring the browser used https, so URLs it builds (a new game's Location) do too. CloudFront replaces a
    # Forwarded header a browser sends, so it can't be faked from outside.
    custom_header {
      name  = "Forwarded"
      value = "proto=https"
    }
  }

  # Everything else: the frontend's files from S3.
  default_cache_behavior {
    target_origin_id       = local.frontend_origin
    viewer_protocol_policy = "redirect-to-https"
    allowed_methods        = ["GET", "HEAD"]
    cached_methods         = ["GET", "HEAD"]
    cache_policy_id        = data.aws_cloudfront_cache_policy.caching_optimized.id
    compress               = true

    function_association {
      event_type   = "viewer-request"
      function_arn = aws_cloudfront_function.spa_routes.arn
    }
  }

  # The server's paths: every method, nothing cached. https-only rather than a redirect: a redirected POST would
  # arrive as a GET.
  dynamic "ordered_cache_behavior" {
    for_each = local.app_paths
    content {
      path_pattern             = ordered_cache_behavior.value
      target_origin_id         = local.app_origin
      viewer_protocol_policy   = "https-only"
      allowed_methods          = ["GET", "HEAD", "OPTIONS", "PUT", "POST", "PATCH", "DELETE"]
      cached_methods           = ["GET", "HEAD"]
      cache_policy_id          = data.aws_cloudfront_cache_policy.caching_disabled.id
      origin_request_policy_id = data.aws_cloudfront_origin_request_policy.all_viewer.id
      compress                 = true
    }
  }

  restrictions {
    geo_restriction {
      restriction_type = "none"
    }
  }

  # The free *.cloudfront.net certificate.
  viewer_certificate {
    cloudfront_default_certificate = true
  }
}
