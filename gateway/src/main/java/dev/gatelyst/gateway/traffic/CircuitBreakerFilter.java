package dev.gatelyst.gateway.traffic;

import dev.gatelyst.gateway.routing.RouteFilterOrder;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import java.util.concurrent.atomic.AtomicBoolean;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.cloud.gateway.route.Route;
import org.springframework.cloud.gateway.support.ServerWebExchangeUtils;
import org.springframework.core.Ordered;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.http.HttpStatus;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.http.server.reactive.ServerHttpRequestDecorator;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

/**
 * Stops calling an upstream that is down, so requests fail fast and the upstream can recover.
 *
 * <p>A client must not be able to cause this for everyone else. So a slow upload is the client's fault, and a
 * call counts as finished once the response starts, however slowly the client reads it.
 */
@Component
class CircuitBreakerFilter implements GlobalFilter, Ordered {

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
    CircuitBreaker breaker = breakerFor(exchange);
    if (!breaker.tryAcquirePermission()) {
      return Mono.error(new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "circuit breaker is open"));
    }
    UpstreamCall call = new UpstreamCall(breaker);
    exchange.getResponse().beforeCommit(() -> Mono.fromRunnable(
        () -> call.answered(exchange.getResponse().getStatusCode())));

    AtomicBoolean uploaded = new AtomicBoolean();
    return chain.filter(trackUpload(exchange, uploaded))
        .onErrorMap(error -> isTimeout(error) && !uploaded.get(), CircuitBreakerFilter::slowClient)
        .doOnError(call::failed)
        .doOnSuccess(done -> call.answered(exchange.getResponse().getStatusCode()))
        .doOnCancel(call::abandoned);
  }

  /** The address is part of the name, so a route that moves to a new upstream starts fresh. */
  private CircuitBreaker breakerFor(ServerWebExchange exchange) {
    Route route = exchange.getRequiredAttribute(ServerWebExchangeUtils.GATEWAY_ROUTE_ATTR);
    return breakers.circuitBreaker(route.getId() + " " + route.getUri());
  }

  private static ServerWebExchange trackUpload(ServerWebExchange exchange, AtomicBoolean uploaded) {
    ServerHttpRequest request = new ServerHttpRequestDecorator(exchange.getRequest()) {
      @Override
      public Flux<DataBuffer> getBody() {
        return super.getBody().doOnComplete(() -> uploaded.set(true));
      }
    };
    return exchange.mutate().request(request).build();
  }

  private static boolean isTimeout(Throwable error) {
    return error instanceof ResponseStatusException e && e.getStatusCode().isSameCodeAs(HttpStatus.GATEWAY_TIMEOUT);
  }

  private static ResponseStatusException slowClient(Throwable cause) {
    return new ResponseStatusException(HttpStatus.REQUEST_TIMEOUT, "the client did not finish its upload", cause);
  }
}
