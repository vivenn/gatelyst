package dev.gatelyst.gateway.traffic;

import dev.gatelyst.gateway.config.GatelystProperties;
import dev.gatelyst.gateway.routing.RouteFilterOrder;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import java.time.Duration;
import java.util.Map;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.cloud.gateway.route.Route;
import org.springframework.cloud.gateway.support.ServerWebExchangeUtils;
import org.springframework.cloud.gateway.support.RouteMetadataUtils;
import org.springframework.core.Ordered;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.Disposable;
import reactor.core.Disposables;
import reactor.core.publisher.Mono;

/**
 * Stops calling an upstream that is down, so requests fail fast and the upstream can recover.
 *
 * <p>A client must not be able to cause this for everyone else. So slow and broken uploads are not counted, and a
 * call counts as finished once the response starts, however slowly the client reads it.
 */
@Component
class CircuitBreakerFilter implements GlobalFilter, Ordered {

  private final CircuitBreakerRegistry breakers;
  private final Duration probeUploadTime;

  CircuitBreakerFilter(CircuitBreakerRegistry breakers, GatelystProperties properties) {
    this.breakers = breakers;
    this.probeUploadTime = properties.circuitBreakerPause().dividedBy(10);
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
    Duration timeout = timeout(exchange);
    Upload upload = new Upload(exchange.getRequest());
    UpstreamCall call = new UpstreamCall(breaker, () -> upload.wasQuick(timeout));
    exchange.getResponse().beforeCommit(() -> Mono.fromRunnable(
        () -> call.answered(exchange.getResponse().getStatusCode())));

    Disposable probeLimit = limitProbe(upload, call);
    return chain.filter(exchange.mutate().request(upload).build())
        .onErrorMap(error -> isTimeout(error) && !upload.wasQuick(timeout), CircuitBreakerFilter::slowClient)
        .doOnError(call::failed)
        .doOnSuccess(done -> call.answered(exchange.getResponse().getStatusCode()))
        .doOnCancel(call::abandoned)
        .doFinally(signal -> probeLimit.dispose());
  }

  /** Only a few calls may test a paused upstream. An unfinished upload must give its place to someone else. */
  private Disposable limitProbe(Upload upload, UpstreamCall call) {
    if (!call.isProbe()) {
      return Disposables.disposed();
    }
    return Mono.delay(probeUploadTime).filter(tick -> !upload.isFinished()).subscribe(tick -> call.abandoned());
  }

  /** The address is part of the name, so a route that moves to a new upstream starts fresh. */
  private CircuitBreaker breakerFor(ServerWebExchange exchange) {
    Route route = exchange.getRequiredAttribute(ServerWebExchangeUtils.GATEWAY_ROUTE_ATTR);
    return breakers.circuitBreaker(route.getId() + " " + route.getUri(),
        Map.of(CircuitBreakerConfiguration.ROUTE_TAG, route.getId()));
  }

  private static Duration timeout(ServerWebExchange exchange) {
    Route route = exchange.getRequiredAttribute(ServerWebExchangeUtils.GATEWAY_ROUTE_ATTR);
    return Duration.ofMillis((long) route.getMetadata().get(RouteMetadataUtils.RESPONSE_TIMEOUT_ATTR));
  }

  private static boolean isTimeout(Throwable error) {
    return error instanceof ResponseStatusException e && e.getStatusCode().isSameCodeAs(HttpStatus.GATEWAY_TIMEOUT);
  }

  private static ResponseStatusException slowClient(Throwable cause) {
    return new ResponseStatusException(HttpStatus.REQUEST_TIMEOUT, "the client sent its request too slowly", cause);
  }
}
