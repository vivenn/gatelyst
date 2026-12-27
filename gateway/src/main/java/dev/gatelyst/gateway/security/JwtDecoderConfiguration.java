package dev.gatelyst.gateway.security;

import dev.gatelyst.gateway.config.GatelystProperties;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtAudienceValidator;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusReactiveJwtDecoder;
import org.springframework.security.oauth2.jwt.ReactiveJwtDecoder;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Scheduler;
import reactor.core.scheduler.Schedulers;

@Configuration(proxyBeanMethods = false)
class JwtDecoderConfiguration {

  private static final Logger LOG = LoggerFactory.getLogger(JwtDecoderConfiguration.class);
  /** How long a key that the login provider withdrew can still be accepted. */
  private static final Duration KEY_LIFETIME = Duration.ofMinutes(5);

  @Bean
  ReactiveJwtDecoder jwtDecoder(GatelystProperties properties, MeterRegistry metrics) {
    GatelystProperties.Jwt jwt = properties.jwt();
    if (!jwt.isConfigured()) {
      return token -> Mono.error(new IllegalStateException("JWT login is not configured"));
    }
    return decoder(jwt, Schedulers.parallel(), metrics);
  }

  /** Spring's decoder keeps the keys it knows forever, so a new one replaces it regularly. */
  static ReactiveJwtDecoder decoder(GatelystProperties.Jwt jwt, Scheduler timer, MeterRegistry metrics) {
    WebClient keys = SigningKeyClient.create(jwt.jwksUri(), timer, metrics);
    OAuth2TokenValidator<Jwt> validator = validator(jwt);
    Mono<ReactiveJwtDecoder> current = Mono.fromSupplier(() -> newDecoder(jwt, keys, validator))
        .cache(KEY_LIFETIME, timer);
    return token -> current.flatMap(decoder -> decoder.decode(token));
  }

  private static ReactiveJwtDecoder newDecoder(GatelystProperties.Jwt jwt, WebClient keys,
      OAuth2TokenValidator<Jwt> validator) {
    NimbusReactiveJwtDecoder decoder = NimbusReactiveJwtDecoder.withJwkSetUri(jwt.jwksUri().toString())
        .jwsAlgorithm(SignatureAlgorithm.RS256)
        .jwsAlgorithm(SignatureAlgorithm.ES256)
        .webClient(keys)
        .build();
    decoder.setJwtValidator(validator);
    return decoder;
  }

  private static OAuth2TokenValidator<Jwt> validator(GatelystProperties.Jwt jwt) {
    List<OAuth2TokenValidator<Jwt>> validators = new ArrayList<>();
    validators.add(JwtValidators.createDefaultWithIssuer(jwt.issuer()));
    if (jwt.audience() == null) {
      LOG.warn("gatelyst.jwt.audience is not set: tokens this issuer made for other services are accepted too");
    } else {
      validators.add(new JwtAudienceValidator(jwt.audience()));
    }
    return new DelegatingOAuth2TokenValidator<>(validators);
  }
}
