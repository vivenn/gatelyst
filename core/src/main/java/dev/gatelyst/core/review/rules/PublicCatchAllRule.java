package dev.gatelyst.core.review.rules;

import dev.gatelyst.core.config.Auth;
import dev.gatelyst.core.config.Route;
import dev.gatelyst.core.review.Finding;
import dev.gatelyst.core.review.Severity;

/** GL002: a public route that matches every path, including ones you forgot about. */
final class PublicCatchAllRule implements RouteRule {

  @Override
  public boolean matches(Route route) {
    return route.auth() == Auth.PUBLIC && PathPatterns.matchesEverything(route.path());
  }

  @Override
  public Finding describe(Route route) {
    return new Finding("GL002", Severity.HIGH, route.id(),
        route.path() + " opens every path of the service to anyone",
        "list the public paths one by one, or use auth: JWT");
  }
}
