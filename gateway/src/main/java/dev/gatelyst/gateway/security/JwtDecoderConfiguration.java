package dev.gatelyst.gateway.security;

import dev.gatelyst.gateway.config.GatelystProperties;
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
import reactor.core.publisher.Mono;

@Configuration(proxyBeanMethods = false)
class JwtDecoderConfiguration {

  private static final Logger LOG = LoggerFactory.getLogger(JwtDecoderConfiguration.class);

  @Bean
  ReactiveJwtDecoder jwtDecoder(GatelystProperties properties) {
    GatelystProperties.Jwt jwt = properties.jwt();
    if (!jwt.isConfigured()) {
      return token -> Mono.error(new IllegalStateException("JWT login is not configured"));
    }
    NimbusReactiveJwtDecoder decoder = NimbusReactiveJwtDecoder.withJwkSetUri(jwt.jwksUri().toString())
        .jwsAlgorithm(SignatureAlgorithm.RS256)
        .jwsAlgorithm(SignatureAlgorithm.ES256)
        .webClient(SigningKeyClient.create(jwt.jwksUri()))
        .build();
    decoder.setJwtValidator(validator(jwt));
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
