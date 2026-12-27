package dev.gatelyst.gateway.config;

import java.net.URI;
import java.nio.file.Path;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/** Process settings, read once at startup. Routes live in the config file and can change at any time. */
@ConfigurationProperties("gatelyst")
public record GatelystProperties(
    @DefaultValue("gatelyst.yml") Path configFile,
    @DefaultValue Jwt jwt,
    @DefaultValue List<String> trustedProxies) {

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
