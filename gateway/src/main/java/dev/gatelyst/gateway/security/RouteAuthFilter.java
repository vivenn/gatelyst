package dev.gatelyst.gateway.security;

import dev.gatelyst.core.config.Auth;
import dev.gatelyst.gateway.routing.RouteFilterOrder;
import java.util.List;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.cloud.gateway.route.Route;
import org.springframework.cloud.gateway.support.ServerWebExchangeUtils;
import org.springframework.core.Ordered;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.ReactiveJwtDecoder;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

/** Checks login on the route that was really matched, so routing and security cannot disagree. */
@Component
public class RouteAuthFilter implements GlobalFilter, Ordered {

  public static final String AUTH_KEY = "gatelyst.auth";
  /** Holds the logged-in user. Missing on public routes. */
  public static final String USER_ATTRIBUTE = "gatelyst.user";
  private static final String SCHEME = "Bearer ";

  private final ReactiveJwtDecoder decoder;

  RouteAuthFilter(ReactiveJwtDecoder decoder) {
    this.decoder = decoder;
  }

  @Override
  public int getOrder() {
    return RouteFilterOrder.LOGIN;
  }

  @Override
  public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
    if (isPublic(exchange)) {
      return chain.filter(exchange);
    }
    return verify(exchange).flatMap(jwt -> {
      if (jwt.getSubject() != null) {
        exchange.getAttributes().put(USER_ATTRIBUTE, jwt.getSubject());
      }
      return chain.filter(exchange);
    });
  }

  /** Anything not marked public needs a login, including routes that lost their marking. */
  private static boolean isPublic(ServerWebExchange exchange) {
    Route route = exchange.getRequiredAttribute(ServerWebExchangeUtils.GATEWAY_ROUTE_ATTR);
    return route.getMetadata().get(AUTH_KEY) == Auth.PUBLIC;
  }

  private Mono<Jwt> verify(ServerWebExchange exchange) {
    List<String> headers = exchange.getRequest().getHeaders().getOrEmpty(HttpHeaders.AUTHORIZATION);
    // With two headers, the upstream could trust the one we did not check.
    if (headers.size() != 1 || !headers.getFirst().regionMatches(true, 0, SCHEME, 0, SCHEME.length())) {
      return Mono.error(unauthorized(exchange));
    }
    return decoder.decode(headers.getFirst().substring(SCHEME.length()).trim())
        .switchIfEmpty(Mono.error(() -> unauthorized(exchange)))
        .onErrorMap(JwtException.class, e -> unauthorized(exchange))
        .onErrorMap(IllegalStateException.class, RouteAuthFilter::loginUnavailable);
  }

  private static ResponseStatusException unauthorized(ServerWebExchange exchange) {
    exchange.getResponse().getHeaders().set(HttpHeaders.WWW_AUTHENTICATE, "Bearer");
    return new ResponseStatusException(HttpStatus.UNAUTHORIZED);
  }

  /** The signing keys could not be fetched. That is our problem, not a bad token. */
  private static ResponseStatusException loginUnavailable(Throwable cause) {
    return new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "login keys unavailable", cause);
  }
}
