package dev.gatelyst.core.review.rules;

import dev.gatelyst.core.config.Route;
import dev.gatelyst.core.review.Finding;
import dev.gatelyst.core.review.Severity;

/** GL005: an upstream that hands out the passwords of the cloud server. */
final class CloudMetadataUpstreamRule implements RouteRule {

  @Override
  public boolean matches(Route route) {
    return Hosts.isCloudMetadata(route.upstream());
  }

  @Override
  public Finding describe(Route route) {
    return new Finding("GL005", Severity.HIGH, route.id(),
        route.upstream() + " is the address where cloud servers get their own passwords",
        "remove this route");
  }
}
