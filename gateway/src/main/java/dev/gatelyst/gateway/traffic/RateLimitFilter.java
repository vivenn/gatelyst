package dev.gatelyst.gateway.traffic;

import dev.gatelyst.core.config.RateLimit;
import dev.gatelyst.gateway.routing.RouteFilterOrder;
import dev.gatelyst.gateway.security.ClientAddressResolver;
import dev.gatelyst.gateway.security.RouteAuthFilter;
import io.github.bucket4j.ConsumptionProbe;
import java.time.Duration;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.cloud.gateway.route.Route;
import org.springframework.cloud.gateway.support.ServerWebExchangeUtils;
import org.springframework.core.Ordered;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

/** Refuses requests above the route's limit, counted per user or, without a login, per address. */
@Component
public class RateLimitFilter implements GlobalFilter, Ordered {

  public static final String LIMIT_KEY = "gatelyst.rate-limit";

  private final RateLimiter limiter;
  private final ClientAddressResolver addresses;

  RateLimitFilter(RateLimiter limiter, ClientAddressResolver addresses) {
    this.limiter = limiter;
    this.addresses = addresses;
  }

  @Override
  public int getOrder() {
    return RouteFilterOrder.RATE_LIMIT;
  }

  @Override
  public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
    Route route = exchange.getRequiredAttribute(ServerWebExchangeUtils.GATEWAY_ROUTE_ATTR);
    if (!(route.getMetadata().get(LIMIT_KEY) instanceof RateLimit limit)) {
      return chain.filter(exchange);
    }
    return limiter.tryRequest(bucketKey(route, limit, exchange), limit)
        .flatMap(result -> result.isConsumed() ? chain.filter(exchange) : Mono.error(tooMany(exchange, result)));
  }

  /** The limit is part of the key, so a changed limit starts fresh instead of using old counts. */
  private String bucketKey(Route route, RateLimit limit, ServerWebExchange exchange) {
    String user = exchange.getAttribute(RouteAuthFilter.USER_ATTRIBUTE);
    String client = user != null ? "user:" + user : "address:" + addresses.clientAddress(exchange.getRequest());
    return "gatelyst:%s:%d/%s:%s".formatted(route.getId(), limit.requests(), limit.per(), client);
  }

  private static ResponseStatusException tooMany(ServerWebExchange exchange, ConsumptionProbe result) {
    long seconds = Duration.ofNanos(result.getNanosToWaitForRefill()).toSeconds() + 1;
    exchange.getResponse().getHeaders().set(HttpHeaders.RETRY_AFTER, Long.toString(seconds));
    return new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS);
  }
}
