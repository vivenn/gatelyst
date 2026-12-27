package dev.gatelyst.gateway.traffic;

import dev.gatelyst.core.config.Auth;
import dev.gatelyst.core.config.RateLimit;
import dev.gatelyst.gateway.config.GatelystProperties;
import dev.gatelyst.gateway.security.RouteAuthFilter;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.cloud.gateway.event.RefreshRoutesEvent;
import org.springframework.cloud.gateway.route.Route;
import org.springframework.cloud.gateway.route.RouteLocator;
import org.springframework.cloud.gateway.route.builder.RouteLocatorBuilder;
import org.springframework.cloud.gateway.support.RouteMetadataUtils;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.netty.DisposableServer;
import reactor.netty.http.client.HttpClient;
import reactor.netty.http.server.HttpServer;

/**
 * Sends practice requests through the gateway before it reports ready, because a fresh JVM is slow.
 *
 * <p>They go to a small local server on a path nobody can guess, so no real upstream is touched. Spring reports
 * the gateway as ready only after this has finished.
 */
@Component
public class WarmUp implements RouteLocator, ApplicationRunner {

  public static final String ROUTE_ID = "gatelyst-warm-up";
  /** Random, so that no client can pass off its requests as practice. */
  public static final String PATH = "/" + ROUTE_ID + "-" + UUID.randomUUID();
  private static final Logger LOG = LoggerFactory.getLogger(WarmUp.class);
  private static final String LOCALHOST = "127.0.0.1";
  private static final int CLIENTS = 16;

  private final Duration duration;
  private final RouteLocatorBuilder builder;
  private final ApplicationEventPublisher events;
  private final Environment environment;
  private volatile List<Route> routes = List.of();

  WarmUp(GatelystProperties properties, RouteLocatorBuilder builder, ApplicationEventPublisher events,
      Environment environment) {
    this.duration = properties.warmUp();
    this.builder = builder;
    this.events = events;
    this.environment = environment;
  }

  @Override
  public Flux<Route> getRoutes() {
    return Flux.fromIterable(routes);
  }

  @Override
  public void run(ApplicationArguments args) {
    if (duration.isZero()) {
      return;
    }
    DisposableServer upstream = HttpServer.create().host(LOCALHOST).port(0)
        .handle((request, response) -> response.sendString(Mono.just("ok")))
        .bindNow();
    try {
      use(List.of(route(upstream.port())));
      sendRequests();
      LOG.info("Warm-up finished after {}", duration);
    } catch (RuntimeException e) {
      LOG.warn("Warm-up skipped, the first requests may be slow: {}", e.toString());
    } finally {
      use(List.of());
      upstream.disposeNow();
    }
  }

  private void sendRequests() {
    String url = "http://" + LOCALHOST + ":" + environment.getRequiredProperty("local.server.port") + PATH;
    Mono<Void> request = HttpClient.create().get().uri(url).responseContent().then();
    Flux.range(0, CLIENTS).flatMap(client -> request.repeat()).take(duration).blockLast();
  }

  private Route route(int port) {
    return builder.routes()
        .route(ROUTE_ID, spec -> spec.path(PATH)
            .metadata(Map.of(
                RouteAuthFilter.AUTH_KEY, Auth.PUBLIC,
                RateLimitFilter.LIMIT_KEY, new RateLimit(1_000_000, Duration.ofSeconds(1)),
                RouteMetadataUtils.RESPONSE_TIMEOUT_ATTR, duration.toMillis()))
            .uri("http://" + LOCALHOST + ":" + port))
        .build().getRoutes().blockFirst();
  }

  private void use(List<Route> newRoutes) {
    routes = newRoutes;
    events.publishEvent(new RefreshRoutesEvent(this));
  }
}
