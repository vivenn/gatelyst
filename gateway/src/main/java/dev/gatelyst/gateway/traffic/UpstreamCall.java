package dev.gatelyst.gateway.traffic;

import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import java.io.IOException;
import java.net.ConnectException;
import java.net.UnknownHostException;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;
import org.springframework.http.HttpStatusCode;
import org.springframework.web.server.ResponseStatusException;

/**
 * Reports one call to the circuit breaker, exactly once.
 *
 * <p>A failure counts only if it is clearly the upstream's fault: we could not connect, or the client had sent its
 * request quickly. Otherwise clients could cut off a healthy upstream by sending slowly. A 500 never counts,
 * because it is usually a bug in one endpoint.
 *
 * <p>While the breaker tests a paused upstream, one good answer ends the pause, because a quiet route may not get more
 * in time. One bad answer does not extend it, because a client can cause that by asking for something slow.
 */
final class UpstreamCall {

  private static final Set<Integer> UNAVAILABLE = Set.of(502, 503, 504);

  private final CircuitBreaker breaker;
  private final CircuitBreaker.State admittedIn;
  private final BooleanSupplier clientWasQuick;
  private final long start;
  private final AtomicBoolean reported = new AtomicBoolean();

  /** The caller must already hold a permission from the breaker. */
  UpstreamCall(CircuitBreaker breaker, BooleanSupplier clientWasQuick) {
    this.breaker = breaker;
    this.admittedIn = breaker.getState();
    this.clientWasQuick = clientWasQuick;
    this.start = breaker.getCurrentTimestamp();
  }

  boolean isProbe() {
    return admittedIn == CircuitBreaker.State.HALF_OPEN;
  }

  void answered(HttpStatusCode status) {
    if (status == null || !UNAVAILABLE.contains(status.value())) {
      report(isProbe() ? breaker::transitionToClosedState
          : () -> breaker.onSuccess(duration(), breaker.getTimestampUnit()));
    } else {
      failed(new ResponseStatusException(status));
    }
  }

  void failed(Throwable error) {
    if (couldNotConnect(error) || isUnavailable(error) && clientWasQuick.getAsBoolean()) {
      report(() -> breaker.onError(duration(), breaker.getTimestampUnit(), error));
    } else {
      abandoned();
    }
  }

  /** Ended without telling us anything about the upstream. */
  void abandoned() {
    report(breaker::releasePermission);
  }

  /** A result from before the breaker changed says nothing about now, and would upset its count of probes. */
  private void report(Runnable outcome) {
    if (reported.compareAndSet(false, true) && breaker.getState() == admittedIn) {
      outcome.run();
    }
  }

  private long duration() {
    return breaker.getCurrentTimestamp() - start;
  }

  private static boolean couldNotConnect(Throwable error) {
    return error instanceof ConnectException || error instanceof UnknownHostException;
  }

  private static boolean isUnavailable(Throwable error) {
    return error instanceof IOException
        || error instanceof ResponseStatusException e && UNAVAILABLE.contains(e.getStatusCode().value());
  }
}
