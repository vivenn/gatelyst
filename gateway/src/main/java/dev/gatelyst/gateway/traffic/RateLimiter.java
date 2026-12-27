package dev.gatelyst.gateway.traffic;

import dev.gatelyst.core.config.RateLimit;
import io.github.bucket4j.BucketConfiguration;
import io.github.bucket4j.ConsumptionProbe;
import io.github.bucket4j.distributed.proxy.AsyncProxyManager;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import reactor.core.publisher.Mono;

/**
 * Counts requests in Redis when several gateway copies share it, and in memory otherwise.
 *
 * <p>If Redis fails, each copy counts on its own. Limits are then looser, but clients are neither blocked nor
 * unlimited.
 */
class RateLimiter {

  private static final Logger LOG = LoggerFactory.getLogger(RateLimiter.class);
  private static final Duration SHARED_TIMEOUT = Duration.ofMillis(200);
  private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(2);

  private final AsyncProxyManager<String> local;
  private final Mono<AsyncProxyManager<String>> shared;
  private final AtomicBoolean sharedFailing = new AtomicBoolean();

  /** @param shared empty when the gateway runs as a single copy */
  RateLimiter(AsyncProxyManager<String> local, Mono<AsyncProxyManager<String>> shared) {
    this.local = local;
    this.shared = shared;
  }

  /**
   * Runs once at startup. Connecting takes longer than a request may wait, so without this the first requests
   * would not be counted together. The gateway still starts when Redis is down.
   */
  void connect() {
    shared
        .flatMap(buckets -> take(buckets, "gatelyst:startup", new RateLimit(1, Duration.ofSeconds(1))))
        .timeout(CONNECT_TIMEOUT)
        .onErrorResume(error -> {
          reportFailure(error);
          return Mono.empty();
        })
        .block();
  }

  Mono<ConsumptionProbe> tryRequest(String key, RateLimit limit) {
    return shared
        .flatMap(buckets -> take(buckets, key, limit))
        .timeout(SHARED_TIMEOUT)
        .doOnNext(probe -> reportRecovery())
        .onErrorResume(error -> {
          reportFailure(error);
          return Mono.empty();
        })
        .switchIfEmpty(Mono.defer(() -> take(local, key, limit)));
  }

  private static Mono<ConsumptionProbe> take(AsyncProxyManager<String> buckets, String key, RateLimit limit) {
    return Mono.fromFuture(() -> buckets.builder()
        .build(key, () -> CompletableFuture.completedFuture(configuration(limit)))
        .tryConsumeAndReturnRemaining(1));
  }

  private static BucketConfiguration configuration(RateLimit limit) {
    return BucketConfiguration.builder()
        .addLimit(bandwidth -> bandwidth.capacity(limit.requests()).refillGreedy(limit.requests(), limit.per()))
        .build();
  }

  boolean isShared() {
    return !sharedFailing.get();
  }

  /** Logs changes only: one line per request would flood the log during an outage. */
  private void reportFailure(Throwable error) {
    if (sharedFailing.compareAndSet(false, true)) {
      LOG.warn("Redis is not answering, each gateway copy now counts rate limits on its own: {}", error.toString());
    }
  }

  private void reportRecovery() {
    if (sharedFailing.compareAndSet(true, false)) {
      LOG.info("Redis is answering again, rate limits are shared");
    }
  }
}
