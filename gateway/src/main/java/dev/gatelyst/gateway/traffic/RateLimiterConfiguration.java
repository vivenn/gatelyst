package dev.gatelyst.gateway.traffic;

import com.github.benmanes.caffeine.cache.Caffeine;
import dev.gatelyst.gateway.config.GatelystProperties;
import io.github.bucket4j.caffeine.Bucket4jCaffeine;
import io.github.bucket4j.distributed.ExpirationAfterWriteStrategy;
import io.github.bucket4j.distributed.proxy.AsyncProxyManager;
import io.github.bucket4j.redis.lettuce.Bucket4jLettuce;
import io.lettuce.core.ClientOptions;
import io.lettuce.core.RedisClient;
import io.lettuce.core.RedisURI;
import io.lettuce.core.codec.ByteArrayCodec;
import io.lettuce.core.codec.RedisCodec;
import io.lettuce.core.codec.StringCodec;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Duration;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import reactor.core.publisher.Mono;

@Configuration(proxyBeanMethods = false)
class RateLimiterConfiguration {

  /** Caps memory use when requests come from very many addresses. */
  private static final long MAX_LOCAL_CLIENTS = 100_000;
  private static final Duration RECONNECT_AFTER_FAILURE = Duration.ofSeconds(1);
  private static final Duration FOREVER = Duration.ofMillis(Long.MAX_VALUE);
  private static final ExpirationAfterWriteStrategy FORGET_IDLE_CLIENTS =
      ExpirationAfterWriteStrategy.basedOnTimeForRefillingBucketUpToMax(Duration.ofSeconds(10));

  @Bean(destroyMethod = "shutdown")
  @ConditionalOnProperty("gatelyst.redis-uri")
  RedisClient redisClient() {
    RedisClient client = RedisClient.create();
    // While disconnected, fail at once instead of queueing requests in memory.
    client.setOptions(ClientOptions.builder()
        .disconnectedBehavior(ClientOptions.DisconnectedBehavior.REJECT_COMMANDS)
        .build());
    return client;
  }

  @Bean(initMethod = "connect")
  RateLimiter rateLimiter(ObjectProvider<RedisClient> redis, GatelystProperties properties, MeterRegistry metrics) {
    RedisClient client = redis.getIfAvailable();
    if (client == null) {
      return new RateLimiter(localBuckets(), Mono.empty());
    }
    RateLimiter limiter = new RateLimiter(localBuckets(),
        sharedBuckets(client, RedisURI.create(properties.redisUri())));
    Gauge.builder("gatelyst.redis.up", limiter, shared -> shared.isShared() ? 1 : 0)
        .description("0 when Redis does not answer and each gateway copy counts rate limits on its own")
        .register(metrics);
    return limiter;
  }

  private static AsyncProxyManager<String> localBuckets() {
    return Bucket4jCaffeine.<String>builderFor(Caffeine.newBuilder().maximumSize(MAX_LOCAL_CLIENTS))
        .expirationAfterWrite(FORGET_IDLE_CLIENTS)
        .build()
        .asAsync();
  }

  /** Keeps one connection. After a failure it tries again, but not for every request. */
  private static Mono<AsyncProxyManager<String>> sharedBuckets(RedisClient client, RedisURI uri) {
    RedisCodec<String, byte[]> codec = RedisCodec.of(StringCodec.UTF8, ByteArrayCodec.INSTANCE);
    return Mono.fromCompletionStage(() -> client.connectAsync(codec, uri))
        .map(connection -> Bucket4jLettuce.casBasedBuilder(connection)
            .expirationAfterWrite(FORGET_IDLE_CLIENTS)
            .build()
            .asAsync())
        .cache(buckets -> FOREVER, error -> RECONNECT_AFTER_FAILURE, () -> Duration.ZERO);
  }
}
