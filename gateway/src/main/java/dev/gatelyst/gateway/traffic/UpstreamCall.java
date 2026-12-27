package dev.gatelyst.gateway.traffic;

import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import java.io.IOException;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import org.springframework.http.HttpStatusCode;
import org.springframework.web.server.ResponseStatusException;

/**
 * Reports one call to the circuit breaker, exactly once.
 *
 * <p>Only "not available" counts as a failure. A 500 is usually a bug in one endpoint, and must not cut off
 * the others.
 */
final class UpstreamCall {

  private static final Set<Integer> UNAVAILABLE = Set.of(502, 503, 504);

  private final CircuitBreaker breaker;
  private final long start;
  private final AtomicBoolean reported = new AtomicBoolean();

  /** The caller must already hold a permission from the breaker. */
  UpstreamCall(CircuitBreaker breaker) {
    this.breaker = breaker;
    this.start = breaker.getCurrentTimestamp();
  }

  void answered(HttpStatusCode status) {
    if (status != null && UNAVAILABLE.contains(status.value())) {
      report(() -> breaker.onError(duration(), breaker.getTimestampUnit(), new ResponseStatusException(status)));
    } else {
      report(() -> breaker.onSuccess(duration(), breaker.getTimestampUnit()));
    }
  }

  void failed(Throwable error) {
    if (isUpstreamFailure(error)) {
      report(() -> breaker.onError(duration(), breaker.getTimestampUnit(), error));
    } else {
      abandoned();
    }
  }

  /** Ended without telling us anything about the upstream. */
  void abandoned() {
    report(breaker::releasePermission);
  }

  private void report(Runnable outcome) {
    if (reported.compareAndSet(false, true)) {
      outcome.run();
    }
  }

  private long duration() {
    return breaker.getCurrentTimestamp() - start;
  }

  private static boolean isUpstreamFailure(Throwable error) {
    return error instanceof IOException
        || error instanceof ResponseStatusException e && UNAVAILABLE.contains(e.getStatusCode().value());
  }
}
