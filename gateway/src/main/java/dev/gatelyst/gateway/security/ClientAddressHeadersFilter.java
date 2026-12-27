package dev.gatelyst.gateway.security;

import java.net.URI;
import java.util.List;
import java.util.Locale;
import org.springframework.cloud.gateway.filter.headers.HttpHeadersFilter;
import org.springframework.core.Ordered;
import org.springframework.http.HttpHeaders;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;

/** Tells the upstream who the client is and drops anything the client made up about itself. */
@Component
class ClientAddressHeadersFilter implements HttpHeadersFilter, Ordered {

  /** Other names for the client address. Upstreams get it in X-Forwarded-For only. */
  private static final List<String> ADDRESS_ALIASES = List.of("Forwarded", "X-Real-IP", "X-Client-IP",
      "X-Cluster-Client-IP", "True-Client-IP", "CF-Connecting-IP", "Fastly-Client-IP");
  private static final String FORWARDED_PREFIX = "x-forwarded-";
  private static final String FORWARDED_PROTO = "X-Forwarded-Proto";
  private static final String FORWARDED_HOST = "X-Forwarded-Host";

  private final ClientAddressResolver addresses;

  ClientAddressHeadersFilter(ClientAddressResolver addresses) {
    this.addresses = addresses;
  }

  /** Last, so no other filter can put an untrusted value back. */
  @Override
  public int getOrder() {
    return Ordered.LOWEST_PRECEDENCE;
  }

  @Override
  public HttpHeaders filter(HttpHeaders input, ServerWebExchange exchange) {
    ServerHttpRequest request = exchange.getRequest();
    URI uri = request.getURI();
    HttpHeaders headers = new HttpHeaders();
    headers.addAll(input);
    ADDRESS_ALIASES.forEach(headers::remove);
    removeForwardedHeaders(headers);
    headers.set(ClientAddressResolver.FORWARDED_FOR, String.join(", ", addresses.addressChain(request)));
    headers.set(FORWARDED_PROTO, trustedOr(request, FORWARDED_PROTO, uri.getScheme()));
    headers.set(FORWARDED_HOST, trustedOr(request, FORWARDED_HOST, uri.getAuthority()));
    return headers;
  }

  private static void removeForwardedHeaders(HttpHeaders headers) {
    List.copyOf(headers.headerNames()).stream()
        .filter(name -> name.toLowerCase(Locale.ROOT).startsWith(FORWARDED_PREFIX))
        .forEach(headers::remove);
  }

  private String trustedOr(ServerHttpRequest request, String name, String actual) {
    String claimed = request.getHeaders().getFirst(name);
    return claimed != null && addresses.isFromTrustedProxy(request) ? claimed : actual;
  }
}
