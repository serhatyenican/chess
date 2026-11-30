# Warns by email before a forgotten server gets expensive. A budget only watches: it never stops or deletes anything.
resource "aws_budgets_budget" "monthly" {
  name         = "chess-monthly"
  budget_type  = "COST"
  limit_amount = tostring(var.monthly_budget_usd)
  limit_unit   = "USD"
  time_unit    = "MONTHLY"

  # Count costs before credits: otherwise a forgotten server paid from free-tier or promotional credits shows as $0
  # and no alert fires until the credits are used up.
  cost_types {
    include_credit = false
  }

  # An early warning: AWS needs a few weeks of spending history before it forecasts, and 80% of the limit comes late.
  # $1 is about a day and a half of a forgotten server (ADR 0013).
  notification {
    notification_type          = "ACTUAL"
    comparison_operator        = "GREATER_THAN"
    threshold                  = 1
    threshold_type             = "ABSOLUTE_VALUE"
    subscriber_email_addresses = [var.alert_email]
  }

  # The money actually spent this month passed 80% of the limit.
  notification {
    notification_type          = "ACTUAL"
    comparison_operator        = "GREATER_THAN"
    threshold                  = 80
    threshold_type             = "PERCENTAGE"
    subscriber_email_addresses = [var.alert_email]
  }

  # AWS's forecast for the whole month passes the limit: catches a server left running early in the month, once AWS
  # has enough spending history to forecast (until then this one stays silent).
  notification {
    notification_type          = "FORECASTED"
    comparison_operator        = "GREATER_THAN"
    threshold                  = 100
    threshold_type             = "PERCENTAGE"
    subscriber_email_addresses = [var.alert_email]
  }
}
