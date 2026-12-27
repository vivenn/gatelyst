package dev.gatelyst.gateway.web;

import io.micrometer.core.instrument.Meter.MeterProvider;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Tags;
import io.micrometer.core.instrument.Timer;
import java.time.Duration;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.springframework.http.HttpMethod;
import org.springframework.stereotype.Component;

/** Counts and times requests by route, method and status. */
@Component
class RequestMetrics {

  private static final Set<String> METHODS =
      Stream.of(HttpMethod.values()).map(HttpMethod::name).collect(Collectors.toUnmodifiableSet());
  private static final Duration[] BUCKETS = Stream.of(5, 10, 25, 50, 100, 250, 500, 1_000, 2_500, 5_000, 10_000)
      .map(Duration::ofMillis).toArray(Duration[]::new);

  private final MeterProvider<Timer> requests;

  RequestMetrics(MeterRegistry registry) {
    this.requests = Timer.builder("gatelyst.requests")
        .description("Requests answered by the gateway")
        .serviceLevelObjectives(BUCKETS)
        .withRegistry(registry);
  }

  void record(String route, String method, int status, Duration duration) {
    requests.withTags(Tags.of("route", route, "method", knownMethod(method), "status", Integer.toString(status)))
        .record(duration);
  }

  /** Clients can invent methods, and each new tag value would take memory forever. */
  private static String knownMethod(String method) {
    return METHODS.contains(method) ? method : "OTHER";
  }
}
