package dev.gatelyst.gateway.security;

import com.nimbusds.jose.jwk.JWKSet;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.netty.channel.ChannelOption;
import java.net.URI;
import java.text.ParseException;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.reactive.ReactorClientHttpConnector;
import org.springframework.web.reactive.function.client.ClientResponse;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Scheduler;
import reactor.netty.http.client.HttpClient;

/**
 * Fetches the login provider's signing keys, but not too often.
 *
 * <p>The JWT decoder asks for the keys again for every token with an unknown key id. Without a limit,
 * anyone could flood the login provider by sending junk tokens to the gateway.
 *
 * <p>While the login provider is down, the last known keys stay in use for a while, so users stay logged in.
 */
final class SigningKeyClient {

  /** Users with a brand-new signing key are refused for this long. Keycloak uses a new key at once. */
  private static final Duration MIN_REFRESH_INTERVAL = Duration.ofSeconds(5);
  private static final Duration RETRY_AFTER_FAILURE = Duration.ofSeconds(1);
  /** Without a timeout, a stuck login provider would hold every request open. */
  private static final Duration TIMEOUT = Duration.ofSeconds(2);

  private static final Duration MAX_OUTAGE = Duration.ofHours(1);
  private static final Logger LOG = LoggerFactory.getLogger(SigningKeyClient.class);

  private record Keys(String json, Instant fetchedAt) {}

  private SigningKeyClient() {}

  static WebClient create(URI jwksUri, Scheduler timer, MeterRegistry metrics) {
    Counter failures = Counter.builder("gatelyst.login.keys.failures")
        .description("Failed attempts to fetch the signing keys of the login provider")
        .register(metrics);
    AtomicReference<Keys> lastKnown = new AtomicReference<>();
    Mono<String> keys = httpClient().get().uri(jwksUri).retrieve().bodyToMono(String.class)
        .doOnNext(SigningKeyClient::requireKeySet)
        .doOnNext(body -> lastKnown.set(new Keys(body, now(timer))))
        .doOnError(error -> failures.increment())
        .onErrorResume(error -> duringOutage(lastKnown.get(), now(timer), error))
        .cache(body -> MIN_REFRESH_INTERVAL, error -> RETRY_AFTER_FAILURE, () -> Duration.ZERO, timer);
    return WebClient.builder()
        .exchangeFunction(request -> keys.map(body -> ClientResponse.create(HttpStatus.OK).body(body).build()))
        .build();
  }

  private static Mono<String> duringOutage(Keys lastKnown, Instant now, Throwable error) {
    if (lastKnown == null || lastKnown.fetchedAt().plus(MAX_OUTAGE).isBefore(now)) {
      return Mono.error(error);
    }
    LOG.warn("Could not refresh the login keys, still using those from {}: {}", lastKnown.fetchedAt(),
        error.toString());
    return Mono.just(lastKnown.json());
  }

  /** An error page sent with status 200 must not replace good keys. */
  private static void requireKeySet(String body) {
    try {
      JWKSet.parse(body);
    } catch (ParseException e) {
      throw new IllegalStateException("The login provider did not send a key set", e);
    }
  }

  private static Instant now(Scheduler timer) {
    return Instant.ofEpochMilli(timer.now(TimeUnit.MILLISECONDS));
  }

  private static WebClient httpClient() {
    HttpClient client = HttpClient.create()
        .option(ChannelOption.CONNECT_TIMEOUT_MILLIS, (int) TIMEOUT.toMillis())
        .responseTimeout(TIMEOUT);
    return WebClient.builder().clientConnector(new ReactorClientHttpConnector(client)).build();
  }
}
