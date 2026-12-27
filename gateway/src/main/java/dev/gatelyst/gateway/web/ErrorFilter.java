package dev.gatelyst.gateway.web;

import java.io.IOException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.security.web.server.firewall.ServerExchangeRejectedException;
import org.springframework.stereotype.Component;
import org.springframework.web.ErrorResponse;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilter;
import org.springframework.web.server.WebFilterChain;
import reactor.core.publisher.Mono;
import tools.jackson.databind.json.JsonMapper;

/** Gives every error the same format (RFC 9457) without revealing internal details. */
@Component
@Order(FilterOrder.ERRORS)
class ErrorFilter implements WebFilter {

  private static final Logger LOG = LoggerFactory.getLogger(ErrorFilter.class);

  private final JsonMapper json;

  ErrorFilter(JsonMapper json) {
    this.json = json;
  }

  @Override
  public Mono<Void> filter(ServerWebExchange exchange, WebFilterChain chain) {
    return chain.filter(exchange).onErrorResume(error -> respond(exchange.getResponse(), error));
  }

  private Mono<Void> respond(ServerHttpResponse response, Throwable error) {
    if (response.isCommitted()) {
      return Mono.error(error);
    }
    HttpStatusCode status = statusFor(error);
    logServerError(status, error);
    response.setStatusCode(status);
    response.getHeaders().setContentType(MediaType.APPLICATION_PROBLEM_JSON);
    byte[] body = json.writeValueAsBytes(ProblemDetail.forStatus(status));
    return response.writeWith(Mono.fromSupplier(() -> response.bufferFactory().wrap(body)));
  }

  private static HttpStatusCode statusFor(Throwable error) {
    return switch (error) {
      case ErrorResponse known -> known.getStatusCode();
      case ServerExchangeRejectedException _ -> HttpStatus.BAD_REQUEST;
      case IOException _ -> HttpStatus.BAD_GATEWAY;
      default -> HttpStatus.INTERNAL_SERVER_ERROR;
    };
  }

  private static void logServerError(HttpStatusCode status, Throwable error) {
    if (status.isSameCodeAs(HttpStatus.INTERNAL_SERVER_ERROR)) {
      LOG.error("Unexpected failure", error);
    } else if (status.is5xxServerError()) {
      LOG.warn("Request failed with {}: {}", status.value(), error.toString());
    }
  }
}
