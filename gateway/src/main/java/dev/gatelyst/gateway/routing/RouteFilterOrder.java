package dev.gatelyst.gateway.routing;

import org.springframework.core.Ordered;

/** The order of checks on a matched route. Login comes first, so limits can count per user. */
public final class RouteFilterOrder {

  public static final int LOGIN = Ordered.HIGHEST_PRECEDENCE + 100;
  public static final int RATE_LIMIT = Ordered.HIGHEST_PRECEDENCE + 200;
  public static final int CIRCUIT_BREAKER = Ordered.HIGHEST_PRECEDENCE + 300;

  private RouteFilterOrder() {}
}
