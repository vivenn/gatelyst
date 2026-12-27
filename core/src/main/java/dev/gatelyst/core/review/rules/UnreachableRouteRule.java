package dev.gatelyst.core.review.rules;

import dev.gatelyst.core.config.Auth;
import dev.gatelyst.core.config.GatewayConfig;
import dev.gatelyst.core.config.Route;
import dev.gatelyst.core.review.Finding;
import dev.gatelyst.core.review.Rule;
import dev.gatelyst.core.review.Severity;
import java.util.List;
import java.util.stream.IntStream;
import java.util.stream.Stream;

/** GL003: a route that is never used, because an earlier one takes all of its requests. */
final class UnreachableRouteRule implements Rule {

  @Override
  public List<Finding> check(GatewayConfig config) {
    List<Route> routes = config.routes();
    return IntStream.range(0, routes.size()).boxed()
        .flatMap(i -> hiddenBy(routes.subList(0, i), routes.get(i)))
        .toList();
  }

  private static Stream<Finding> hiddenBy(List<Route> earlierRoutes, Route route) {
    return earlierRoutes.stream()
        .filter(earlier -> PathPatterns.covers(earlier.path(), route.path()))
        .limit(1)
        .map(earlier -> describe(earlier, route));
  }

  private static Finding describe(Route earlier, Route route) {
    boolean loginSkipped = earlier.auth() == Auth.PUBLIC && route.auth() == Auth.JWT;
    return new Finding("GL003", loginSkipped ? Severity.HIGH : Severity.MEDIUM, route.id(),
        "never used: route " + earlier.id() + " (" + earlier.path() + ") comes first and takes its requests"
            + (loginSkipped ? ", without a login" : ""),
        "move this route above " + earlier.id());
  }
}
