package dev.gatelyst.gateway.routing;

import dev.gatelyst.core.config.Auth;
import dev.gatelyst.core.config.GatewayConfig;
import dev.gatelyst.core.config.InvalidConfigException;
import dev.gatelyst.gateway.config.GatelystProperties;
import dev.gatelyst.gateway.security.RouteAuthFilter;
import dev.gatelyst.gateway.traffic.RateLimitFilter;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.cloud.gateway.route.Route;
import org.springframework.cloud.gateway.route.builder.RouteLocatorBuilder;
import org.springframework.cloud.gateway.support.RouteMetadataUtils;
import org.springframework.stereotype.Component;

/** Translates our config into Spring Cloud Gateway routes. */
@Component
class RouteFactory {

  private final RouteLocatorBuilder builder;
  private final boolean loginAvailable;

  RouteFactory(RouteLocatorBuilder builder, GatelystProperties properties) {
    this.builder = builder;
    this.loginAvailable = properties.jwt().isConfigured();
  }

  List<Route> create(GatewayConfig config) {
    return config.routes().stream().map(this::create).toList();
  }

  private Route create(dev.gatelyst.core.config.Route route) {
    if (route.auth() == Auth.JWT && !loginAvailable) {
      throw new InvalidConfigException(List.of(
          route.id() + ": auth JWT needs gatelyst.jwt.jwks-uri and gatelyst.jwt.issuer"));
    }
    try {
      return builder.routes()
          .route(route.id(), spec -> spec.path(route.path())
              .metadata(metadata(route))
              .uri(route.upstream()))
          .build().getRoutes().blockFirst();
    } catch (RuntimeException e) {
      throw new InvalidConfigException(route.id() + ": path is not valid: " + route.path(), e);
    }
  }

  /** The filters read their settings for each route from here. */
  private static Map<String, Object> metadata(dev.gatelyst.core.config.Route route) {
    Map<String, Object> metadata = new HashMap<>();
    metadata.put(RouteAuthFilter.AUTH_KEY, route.auth());
    metadata.put(RouteMetadataUtils.RESPONSE_TIMEOUT_ATTR, route.timeout().toMillis());
    if (route.rateLimit() != null) {
      metadata.put(RateLimitFilter.LIMIT_KEY, route.rateLimit());
    }
    return metadata;
  }
}
