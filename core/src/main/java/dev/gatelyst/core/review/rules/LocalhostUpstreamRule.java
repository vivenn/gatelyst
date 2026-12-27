package dev.gatelyst.core.review.rules;

import dev.gatelyst.core.config.Route;
import dev.gatelyst.core.review.Finding;
import dev.gatelyst.core.review.Severity;

/** GL010: an upstream on the same machine, which in a container is the gateway itself. */
final class LocalhostUpstreamRule implements RouteRule {

  @Override
  public boolean matches(Route route) {
    return Hosts.isThisMachine(route.upstream());
  }

  @Override
  public Finding describe(Route route) {
    return new Finding("GL010", Severity.LOW, route.id(),
        route.upstream() + " is this machine. In a container, that is the gateway itself",
        "use the name of the service");
  }
}
