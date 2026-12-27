package dev.gatelyst.core.review.rules;

import dev.gatelyst.core.config.Auth;
import dev.gatelyst.core.config.Route;
import dev.gatelyst.core.review.Finding;
import dev.gatelyst.core.review.Severity;

/** GL007: a public route without a rate limit. */
final class UnlimitedPublicRouteRule implements RouteRule {

  @Override
  public boolean matches(Route route) {
    return route.auth() == Auth.PUBLIC && route.rateLimit() == null && !UnlimitedLoginPathRule.isLoginPath(route);
  }

  @Override
  public Finding describe(Route route) {
    return new Finding("GL007", Severity.MEDIUM, route.id(),
        "anyone can call " + route.path() + " as often as they like",
        "add a limit that fits, for example rateLimit: {requests: 100, per: PT1M}");
  }
}
