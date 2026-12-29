package dev.gatelyst.gateway.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nimbusds.jose.jwk.RSAKey;
import dev.gatelyst.gateway.TestServices;
import dev.gatelyst.gateway.config.GatelystProperties;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.net.URI;
import java.time.Duration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.ReactiveJwtDecoder;
import reactor.test.scheduler.VirtualTimeScheduler;

class SigningKeyTest {

  private final VirtualTimeScheduler clock = VirtualTimeScheduler.create();
  private final ReactiveJwtDecoder decoder = JwtDecoderConfiguration.decoder(new GatelystProperties.Jwt(
      URI.create(TestServices.url() + "/keys"), TestServices.ISSUER, TestServices.AUDIENCE), clock, new SimpleMeterRegistry());

  @AfterEach
  void repairTheLoginProvider() {
    TestServices.keysAvailable(true);
    TestServices.useKey(TestServices.KEY);
  }

  @Test
  void stopsTrustingAWithdrawnKey() {
    RSAKey newKey = TestServices.newKey("new");
    login(TestServices.KEY);

    TestServices.useKey(newKey);
    clock.advanceTimeBy(Duration.ofMinutes(5));

    assertThatThrownBy(() -> login(TestServices.KEY)).isInstanceOf(JwtException.class);
    login(newKey);
  }

  @Test
  void acceptsABrandNewKeyWithinSeconds() {
    RSAKey newKey = TestServices.newKey("new");
    login(TestServices.KEY);

    TestServices.useKey(newKey);
    clock.advanceTimeBy(Duration.ofSeconds(6));

    login(newKey);
  }

  @Test
  void survivesAShortOutageOfTheLoginProviderButNotALongOne() {
    login(TestServices.KEY);

    TestServices.keysAvailable(false);
    clock.advanceTimeBy(Duration.ofMinutes(50));
    login(TestServices.KEY);
    clock.advanceTimeBy(Duration.ofMinutes(15));

    assertThatThrownBy(() -> login(TestServices.KEY)).isInstanceOf(IllegalStateException.class);
  }

  private void login(RSAKey key) {
    String token = TestServices.token(TestServices.validClaims().build(), key);
    assertThat(decoder.decode(token).block(Duration.ofSeconds(5))).isNotNull();
  }
}
