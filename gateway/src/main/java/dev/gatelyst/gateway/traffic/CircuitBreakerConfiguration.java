package dev.gatelyst.gateway.traffic;

import dev.gatelyst.gateway.config.GatelystProperties;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig.SlidingWindowType;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
class CircuitBreakerConfiguration {

  static final String ROUTE_TAG = "route";
  private static final Logger LOG = LoggerFactory.getLogger(CircuitBreakerConfiguration.class);

  /**
   * Opens when at least half of the calls in the last 10 seconds failed. A window of time, not of calls, keeps a
   * short hiccup from cutting off a busy upstream.
   */
  @Bean
  CircuitBreakerRegistry circuitBreakerRegistry(GatelystProperties properties, MeterRegistry metrics) {
    CircuitBreakerRegistry registry = CircuitBreakerRegistry.of(CircuitBreakerConfig.custom()
        .slidingWindowType(SlidingWindowType.TIME_BASED)
        .slidingWindowSize(10)
        .minimumNumberOfCalls(10)
        .failureRateThreshold(50)
        .waitDurationInOpenState(properties.circuitBreakerPause())
        // One trial call decides. A quiet route would not get more of them before the time below is over.
        .permittedNumberOfCallsInHalfOpenState(1)
        .maxWaitDurationInHalfOpenState(properties.circuitBreakerPause())
        .build());
    registry.getEventPublisher().onEntryAdded(added -> reportChanges(added.getAddedEntry(), metrics));
    return registry;
  }

  /** The counter exists before the first failure, because Prometheus only sees changes of a value it knows. */
  private static void reportChanges(CircuitBreaker breaker, MeterRegistry metrics) {
    Counter opened = Counter.builder("gatelyst.circuit.breaker.opened")
        .description("How often the gateway stopped calling an upstream")
        .tag(ROUTE_TAG, breaker.getTags().get(ROUTE_TAG))
        .register(metrics);
    breaker.getEventPublisher().onStateTransition(change -> {
      LOG.warn("Circuit breaker for {}: {}", change.getCircuitBreakerName(), change.getStateTransition());
      if (change.getStateTransition().getToState() == CircuitBreaker.State.OPEN) {
        opened.increment();
      }
    });
  }
}
