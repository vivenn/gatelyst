package dev.gatelyst.gateway.web;

import dev.gatelyst.core.log.RequestLog;
import dev.gatelyst.gateway.security.ClientAddressResolver;
import dev.gatelyst.gateway.traffic.WarmUp;
import java.time.Duration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.web.server.context.WebServerApplicationContext;
import org.springframework.cloud.gateway.route.Route;
import org.springframework.cloud.gateway.support.ServerWebExchangeUtils;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatusCode;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilter;
import org.springframework.web.server.WebFilterChain;
import reactor.core.publisher.Mono;
import reactor.core.publisher.SignalType;

/**
 * Logs and measures the traffic, without health checks and practice requests. Query strings and headers are left out
 * because they can hold secrets.
 */
@Component
@Order(FilterOrder.ACCESS_LOG)
class AccessLogFilter implements WebFilter {

  private static final Logger LOG = LoggerFactory.getLogger(RequestLog.LOGGER);
  private static final int CLIENT_CLOSED_REQUEST = 499;
  /** Clients choose these, and must not be able to fill the disk or Redis with them. */
  private static final int MAX_PATH = 500;
  private static final int MAX_METHOD = 20;

  private final ClientAddressResolver addresses;
  private final RequestMetrics metrics;

  AccessLogFilter(ClientAddressResolver addresses, RequestMetrics metrics) {
    this.addresses = addresses;
    this.metrics = metrics;
  }

  @Override
  public Mono<Void> filter(ServerWebExchange exchange, WebFilterChain chain) {
    if (!isTraffic(exchange)) {
      return chain.filter(exchange);
    }
    long start = System.nanoTime();
    return chain.filter(exchange).doFinally(signal -> report(exchange, signal, Duration.ofNanos(System.nanoTime() - start)));
  }

  private static boolean isTraffic(ServerWebExchange exchange) {
    return !WebServerApplicationContext.hasServerNamespace(exchange.getApplicationContext(), "management")
        && !exchange.getRequest().getPath().value().equals(WarmUp.PATH);
  }

  private void report(ServerWebExchange exchange, SignalType signal, Duration duration) {
    Route route = exchange.getAttribute(ServerWebExchangeUtils.GATEWAY_ROUTE_ATTR);
    String routeId = route == null ? "none" : route.getId();
    var request = exchange.getRequest();
    int status = status(exchange, signal);
    metrics.record(routeId, request.getMethod().name(), status, duration);
    LOG.atInfo()
        .addKeyValue("client", addresses.clientAddress(request))
        .addKeyValue("method", shortened(request.getMethod().name(), MAX_METHOD))
        .addKeyValue("path", shortened(request.getPath().value(), MAX_PATH))
        .addKeyValue("route", routeId)
        .addKeyValue("status", status)
        .addKeyValue("ms", duration.toMillis())
        .log("request");
  }

  /** Leaves out the middle, because the end of a path often says the most. */
  private static String shortened(String text, int maxLength) {
    int half = maxLength / 2;
    return text.length() <= maxLength ? text
        : text.substring(0, half) + "..." + text.substring(text.length() - half);
  }

  private static int status(ServerWebExchange exchange, SignalType signal) {
    if (signal == SignalType.CANCEL) {
      return CLIENT_CLOSED_REQUEST;
    }
    HttpStatusCode status = exchange.getResponse().getStatusCode();
    return status == null ? 200 : status.value();
  }
}
