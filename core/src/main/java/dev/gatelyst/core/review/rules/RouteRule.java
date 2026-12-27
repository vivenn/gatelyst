package dev.gatelyst.core.review.rules;

import dev.gatelyst.core.config.GatewayConfig;
import dev.gatelyst.core.config.Route;
import dev.gatelyst.core.review.Finding;
import dev.gatelyst.core.review.Rule;
import java.util.List;

/** A check that looks at one route at a time. */
interface RouteRule extends Rule {

  boolean matches(Route route);

  Finding describe(Route route);

  @Override
  default List<Finding> check(GatewayConfig config) {
    return config.routes().stream().filter(this::matches).map(this::describe).toList();
  }
}
