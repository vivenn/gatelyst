package dev.gatelyst.gateway.config;

import java.net.URI;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Process settings, read once at startup. Routes live in the config file and can change at any time.
 *
 * @param redisUri null when the gateway runs as a single copy
 * @param logRedisUri null when the request log only goes to the console
 */
@ConfigurationProperties("gatelyst")
public record GatelystProperties(
    @DefaultValue("gatelyst.yml") Path configFile,
    @DefaultValue Jwt jwt,
    @DefaultValue List<String> trustedProxies,
    URI redisUri,
    URI logRedisUri,
    @DefaultValue("250000") long logRedisMaxLines,
    @DefaultValue("10s") Duration circuitBreakerPause,
    @DefaultValue("5s") Duration warmUp) {

  public GatelystProperties {
    if (logRedisMaxLines < 1) {
      throw new IllegalArgumentException("gatelyst.log-redis-max-lines must be above zero");
    }
  }

  public record Jwt(URI jwksUri, String issuer, String audience) {

    public Jwt {
      if ((jwksUri == null) != (issuer == null)) {
        throw new IllegalArgumentException("gatelyst.jwt.jwks-uri and gatelyst.jwt.issuer must be set together");
      }
    }

    public boolean isConfigured() {
      return jwksUri != null;
    }
  }
}
