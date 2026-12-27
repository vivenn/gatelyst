package dev.gatelyst.gateway.traffic;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreaker.State;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import java.io.IOException;
import java.net.ConnectException;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

class UpstreamCallTest {

  private final CircuitBreaker breaker = CircuitBreaker.of("test", CircuitBreakerConfig.custom()
      .slidingWindowSize(2).minimumNumberOfCalls(2).permittedNumberOfCallsInHalfOpenState(1).build());

  @Test
  void failuresCountOnlyWhenTheClientWasQuick() {
    call(false).failed(new IOException("closed"));
    call(false).answered(HttpStatus.SERVICE_UNAVAILABLE);
    assertThat(breaker.getMetrics().getNumberOfFailedCalls()).isZero();

    call(true).failed(new IOException("closed"));
    call(true).answered(HttpStatus.SERVICE_UNAVAILABLE);
    assertThat(breaker.getState()).isEqualTo(State.OPEN);
  }

  @Test
  void aFailedConnectionAlwaysCounts() {
    call(false).failed(new ConnectException("refused"));
    call(false).failed(new ConnectException("refused"));

    assertThat(breaker.getState()).isEqualTo(State.OPEN);
  }

  @Test
  void oldCallsDoNotAddProbesOrDecideThem() {
    UpstreamCall oldAbandoned = call(true);
    UpstreamCall oldFailed = call(true);
    breaker.transitionToOpenState();
    breaker.transitionToHalfOpenState();

    oldAbandoned.abandoned();
    oldFailed.failed(new IOException("closed"));

    assertThat(breaker.getState()).isEqualTo(State.HALF_OPEN);
    assertThat(breaker.tryAcquirePermission()).isTrue();
    assertThat(breaker.tryAcquirePermission()).isFalse();
  }

  private UpstreamCall call(boolean clientWasQuick) {
    assertThat(breaker.tryAcquirePermission()).isTrue();
    return new UpstreamCall(breaker, () -> clientWasQuick);
  }
}
