package dev.gatelyst.gateway.traffic;

import dev.gatelyst.gateway.routing.RouteFilterOrder;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import io.github.resilience4j.reactor.circuitbreaker.operator.CircuitBreakerOperator;
import java.io.IOException;
import java.util.Set;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.cloud.gateway.route.Route;
import org.springframework.cloud.gateway.support.ServerWebExchangeUtils;
import org.springframework.core.Ordered;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

/**
 * Stops calling an upstream that is down, so requests fail fast and the upstream can recover.
 *
 * <p>Only "not available" counts as a failure. A 500 is usually a bug in one endpoint, and must not cut off
 * the others.
 */
@Component
class CircuitBreakerFilter implements GlobalFilter, Ordered {

  private static final Set<Integer> UNAVAILABLE = Set.of(502, 503, 504);

  private final CircuitBreakerRegistry breakers;

  CircuitBreakerFilter(CircuitBreakerRegistry breakers) {
    this.breakers = breakers;
  }

  @Override
  public int getOrder() {
    return RouteFilterOrder.CIRCUIT_BREAKER;
  }

  @Override
  public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
    return chain.filter(exchange)
        .then(Mono.defer(() -> failIfUnavailable(exchange.getResponse().getStatusCode())))
        .transformDeferred(CircuitBreakerOperator.of(breakerFor(exchange)))
        // The client already has the upstream's own answer. The error was only for the breaker.
        .onErrorResume(UpstreamUnavailableException.class, e -> Mono.empty())
        .onErrorMap(CallNotPermittedException.class, CircuitBreakerFilter::upstreamPaused);
  }

  static boolean isUpstreamFailure(Throwable error) {
    return switch (error) {
      case UpstreamUnavailableException _, IOException _ -> true;
      case ResponseStatusException e -> UNAVAILABLE.contains(e.getStatusCode().value());
      default -> false;
    };
  }

  /** The address is part of the name, so a route that moves to a new upstream starts fresh. */
  private CircuitBreaker breakerFor(ServerWebExchange exchange) {
    Route route = exchange.getRequiredAttribute(ServerWebExchangeUtils.GATEWAY_ROUTE_ATTR);
    return breakers.circuitBreaker(route.getId() + " " + route.getUri());
  }

  private static Mono<Void> failIfUnavailable(HttpStatusCode status) {
    return status != null && UNAVAILABLE.contains(status.value())
        ? Mono.error(new UpstreamUnavailableException())
        : Mono.empty();
  }

  private static ResponseStatusException upstreamPaused(Throwable cause) {
    return new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "circuit breaker is open", cause);
  }

  private static final class UpstreamUnavailableException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    UpstreamUnavailableException() {
      super("upstream unavailable", null, false, false);
    }
  }
}
