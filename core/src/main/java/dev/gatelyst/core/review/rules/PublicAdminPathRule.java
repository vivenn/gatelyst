package dev.gatelyst.core.review.rules;

import dev.gatelyst.core.config.Auth;
import dev.gatelyst.core.config.Route;
import dev.gatelyst.core.review.Finding;
import dev.gatelyst.core.review.Severity;
import java.util.Set;

/** GL001: an admin path that anyone can open. */
final class PublicAdminPathRule implements RouteRule {

  private static final Set<String> ADMIN_SEGMENTS =
      Set.of("admin", "internal", "actuator", "manage", "management", "console", "debug");

  @Override
  public boolean matches(Route route) {
    return route.auth() == Auth.PUBLIC && PathPatterns.hasSegment(route.path(), ADMIN_SEGMENTS);
  }

  @Override
  public Finding describe(Route route) {
    return new Finding("GL001", Severity.HIGH, route.id(),
        route.path() + " looks like an admin path, but anyone can open it",
        "auth: JWT");
  }
}
