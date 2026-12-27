package dev.gatelyst.gateway.security;

import io.netty.channel.ChannelOption;
import java.net.URI;
import java.time.Duration;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.reactive.ReactorClientHttpConnector;
import org.springframework.web.reactive.function.client.ClientResponse;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;
import reactor.netty.http.client.HttpClient;

/**
 * Fetches the login provider's signing keys, but not too often.
 *
 * <p>The JWT decoder asks for the keys again for every token with an unknown key id. Without a limit,
 * anyone could flood the login provider by sending junk tokens to the gateway.
 */
final class SigningKeyClient {

  /** A brand-new signing key can take this long to be accepted. */
  private static final Duration MIN_REFRESH_INTERVAL = Duration.ofSeconds(30);
  private static final Duration RETRY_AFTER_FAILURE = Duration.ofSeconds(1);
  /** Without a timeout, a stuck login provider would hold every request open. */
  private static final Duration TIMEOUT = Duration.ofSeconds(2);

  private SigningKeyClient() {}

  static WebClient create(URI jwksUri) {
    Mono<String> keys = httpClient().get().uri(jwksUri).retrieve().bodyToMono(String.class)
        .cache(body -> MIN_REFRESH_INTERVAL, error -> RETRY_AFTER_FAILURE, () -> Duration.ZERO);
    return WebClient.builder()
        .exchangeFunction(request -> keys.map(body -> ClientResponse.create(HttpStatus.OK).body(body).build()))
        .build();
  }

  private static WebClient httpClient() {
    HttpClient client = HttpClient.create()
        .option(ChannelOption.CONNECT_TIMEOUT_MILLIS, (int) TIMEOUT.toMillis())
        .responseTimeout(TIMEOUT);
    return WebClient.builder().clientConnector(new ReactorClientHttpConnector(client)).build();
  }
}
