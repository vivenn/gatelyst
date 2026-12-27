package dev.gatelyst.gateway.traffic;

import dev.gatelyst.gateway.config.GatelystProperties;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
class CircuitBreakerConfiguration {

  /** Opens when at least half of the last 20 calls failed, once 10 calls were made. */
  @Bean
  CircuitBreakerRegistry circuitBreakerRegistry(GatelystProperties properties) {
    return CircuitBreakerRegistry.of(CircuitBreakerConfig.custom()
        .slidingWindowSize(20)
        .minimumNumberOfCalls(10)
        .failureRateThreshold(50)
        .waitDurationInOpenState(properties.circuitBreakerPause())
        .permittedNumberOfCallsInHalfOpenState(3)
        .recordException(CircuitBreakerFilter::isUpstreamFailure)
        .build());
  }
}
