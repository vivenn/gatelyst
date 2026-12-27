package dev.gatelyst.core.review.rules;

import dev.gatelyst.core.config.RateLimit;
import dev.gatelyst.core.config.Route;
import dev.gatelyst.core.review.Finding;
import dev.gatelyst.core.review.Severity;

/** GL009: a rate limit that is too high to stop anyone. */
final class LooseRateLimitRule implements RouteRule {

  private static final int MAX_PER_SECOND = 100;

  @Override
  public boolean matches(Route route) {
    return route.rateLimit() != null && requestsPerSecond(route.rateLimit()) > MAX_PER_SECOND;
  }

  @Override
  public Finding describe(Route route) {
    return new Finding("GL009", Severity.LOW, route.id(),
        "one client may send " + Math.round(requestsPerSecond(route.rateLimit())) + " requests a second",
        "lower the limit to what one real client needs");
  }

  private static double requestsPerSecond(RateLimit limit) {
    return limit.requests() / (limit.per().toSeconds() + limit.per().getNano() / 1e9);
  }
}
