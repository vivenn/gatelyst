package dev.gatelyst.core.review.rules;

import dev.gatelyst.core.config.Route;
import dev.gatelyst.core.review.Finding;
import dev.gatelyst.core.review.Severity;
import java.time.Duration;

/** GL008: a timeout so long that a stuck service piles up open requests. */
final class LongTimeoutRule implements RouteRule {

  private static final Duration MAX = Duration.ofSeconds(30);

  @Override
  public boolean matches(Route route) {
    return route.timeout().compareTo(MAX) > 0;
  }

  @Override
  public Finding describe(Route route) {
    return new Finding("GL008", Severity.LOW, route.id(),
        "requests may wait " + route.timeout().toSeconds() + " seconds, so a stuck service piles up open requests",
        "timeout: PT30S or less");
  }
}
