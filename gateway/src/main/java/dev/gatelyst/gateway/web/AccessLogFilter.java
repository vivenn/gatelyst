package dev.gatelyst.gateway.web;

import dev.gatelyst.gateway.security.ClientAddressResolver;
import dev.gatelyst.gateway.traffic.WarmUp;
import java.time.Duration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.event.Level;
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

/** Writes one line per request. Query strings and headers are left out because they can hold secrets. */
@Component
@Order(FilterOrder.ACCESS_LOG)
class AccessLogFilter implements WebFilter {

  private static final Logger LOG = LoggerFactory.getLogger("gatelyst.access");
  private static final int CLIENT_CLOSED_REQUEST = 499;

  private final ClientAddressResolver addresses;

  AccessLogFilter(ClientAddressResolver addresses) {
    this.addresses = addresses;
  }

  @Override
  public Mono<Void> filter(ServerWebExchange exchange, WebFilterChain chain) {
    long start = System.nanoTime();
    return chain.filter(exchange).doFinally(signal -> log(exchange, signal, start));
  }

  private void log(ServerWebExchange exchange, SignalType signal, long start) {
    var request = exchange.getRequest();
    Route route = exchange.getAttribute(ServerWebExchangeUtils.GATEWAY_ROUTE_ATTR);
    LOG.atLevel(isWarmUp(route) ? Level.DEBUG : Level.INFO)
        .addKeyValue("client", addresses.clientAddress(request))
        .addKeyValue("method", request.getMethod().name())
        .addKeyValue("path", request.getPath().value())
        .addKeyValue("route", route == null ? "none" : route.getId())
        .addKeyValue("status", status(exchange, signal))
        .addKeyValue("ms", Duration.ofNanos(System.nanoTime() - start).toMillis())
        .log("request");
  }

  private static boolean isWarmUp(Route route) {
    return route != null && route.getId().equals(WarmUp.ROUTE_ID);
  }

  private static int status(ServerWebExchange exchange, SignalType signal) {
    if (signal == SignalType.CANCEL) {
      return CLIENT_CLOSED_REQUEST;
    }
    HttpStatusCode status = exchange.getResponse().getStatusCode();
    return status == null ? 200 : status.value();
  }
}
