package dev.gatelyst.gateway.web;

import org.springframework.core.annotation.Order;
import org.springframework.security.web.server.firewall.StrictServerWebExchangeFirewall;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilter;
import org.springframework.web.server.WebFilterChain;
import reactor.core.publisher.Mono;

/**
 * Refuses paths that the gateway and an upstream could read differently, such as
 * {@code /public/../private}. Otherwise a public route could be used to reach a protected path.
 */
@Component
@Order(FilterOrder.REQUEST_FIREWALL)
class RequestFirewallFilter implements WebFilter {

  private final StrictServerWebExchangeFirewall firewall = new StrictServerWebExchangeFirewall();

  @Override
  public Mono<Void> filter(ServerWebExchange exchange, WebFilterChain chain) {
    return firewall.getFirewalledExchange(exchange).flatMap(chain::filter);
  }
}
