package dev.gatelyst.core.review.rules;

import dev.gatelyst.core.config.Auth;
import dev.gatelyst.core.config.Route;
import dev.gatelyst.core.review.Finding;
import dev.gatelyst.core.review.Severity;
import java.util.Set;

/** GL006: a login path where anyone can try passwords without a limit. */
final class UnlimitedLoginPathRule implements RouteRule {

  private static final Set<String> LOGIN_SEGMENTS = Set.of("login", "signin", "sign-in", "logon", "token", "password",
      "forgot-password", "reset-password", "otp", "mfa", "register", "signup", "sign-up");

  @Override
  public boolean matches(Route route) {
    return route.auth() == Auth.PUBLIC && route.rateLimit() == null && isLoginPath(route);
  }

  @Override
  public Finding describe(Route route) {
    return new Finding("GL006", Severity.HIGH, route.id(),
        route.path() + " looks like a login path, and anyone can try passwords there without a limit",
        "rateLimit: {requests: 10, per: PT1M}");
  }

  static boolean isLoginPath(Route route) {
    return PathPatterns.hasSegment(route.path(), LOGIN_SEGMENTS);
  }
}
