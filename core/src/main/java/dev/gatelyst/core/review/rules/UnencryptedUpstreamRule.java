package dev.gatelyst.core.review.rules;

import dev.gatelyst.core.config.Auth;
import dev.gatelyst.core.config.Route;
import dev.gatelyst.core.review.Finding;
import dev.gatelyst.core.review.Severity;

/** GL004: a service outside the private network that is called without encryption. */
final class UnencryptedUpstreamRule implements RouteRule {

  @Override
  public boolean matches(Route route) {
    return route.upstream().getScheme().equals("http") && !Hosts.isPrivateNetwork(route.upstream())
        && !Hosts.isThisMachine(route.upstream()) && !Hosts.isCloudMetadata(route.upstream());
  }

  @Override
  public Finding describe(Route route) {
    return new Finding("GL004", route.auth() == Auth.JWT ? Severity.HIGH : Severity.MEDIUM, route.id(),
        route.upstream() + " is called without encryption, so others can read the requests"
            + (route.auth() == Auth.JWT ? " and the login tokens" : ""),
        "use https");
  }
}
