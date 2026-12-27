package dev.gatelyst.gateway;

import static dev.gatelyst.gateway.TestServices.KEY;
import static dev.gatelyst.gateway.TestServices.token;
import static dev.gatelyst.gateway.TestServices.validClaims;
import static org.assertj.core.api.Assertions.assertThat;

import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.PlainJWT;
import java.net.http.HttpResponse;
import java.time.Instant;
import java.util.Date;
import org.junit.jupiter.api.Test;

class LoginTest extends GatewayTestSupport {

  @Test
  void acceptsAValidToken() {
    assertThat(callWith("Bearer " + token(validClaims().build(), KEY)).statusCode()).isEqualTo(200);
    assertThat(callWith("bearer " + token(validClaims().build(), KEY)).statusCode()).isEqualTo(200);
  }

  @Test
  void refusesAMissingOrMalformedToken() {
    var response = get("/private/orders");

    assertThat(response.statusCode()).isEqualTo(401);
    assertThat(response.headers().firstValue("WWW-Authenticate")).hasValue("Bearer");
    assertThat(callWith("Bearer junk").statusCode()).isEqualTo(401);
    assertThat(callWith("Bearer ").statusCode()).isEqualTo(401);
    assertThat(callWith("Basic dXNlcjpwYXNz").statusCode()).isEqualTo(401);
  }

  @Test
  void refusesTwoAuthorizationHeaders() {
    String valid = "Bearer " + token(validClaims().build(), KEY);

    var response = get("/private/orders", "Authorization", valid, "Authorization", "Bearer someone-else");

    assertThat(response.statusCode()).isEqualTo(401);
  }

  @Test
  void refusesAnExpiredToken() {
    assertRefused(validClaims().expirationTime(Date.from(Instant.now().minusSeconds(3_600))).build());
  }

  @Test
  void refusesATokenFromAnotherIssuer() {
    assertRefused(validClaims().issuer("https://other.example.com").build());
  }

  @Test
  void refusesATokenMadeForAnotherService() {
    assertRefused(validClaims().audience("another-service").build());
  }

  @Test
  void refusesATokenSignedWithAnotherKey() {
    var impostor = TestServices.newKey(KEY.getKeyID());

    assertThat(callWith("Bearer " + token(validClaims().build(), impostor)).statusCode()).isEqualTo(401);
  }

  @Test
  void refusesAnUnsignedToken() {
    assertThat(callWith("Bearer " + new PlainJWT(validClaims().build()).serialize()).statusCode()).isEqualTo(401);
  }

  @Test
  void junkTokensCannotFloodTheLoginProvider() {
    String junk = token(validClaims().build(), TestServices.newKey("unknown"));
    int before = TestServices.KEY_REQUESTS.get();

    for (int i = 0; i < 20; i++) {
      assertThat(callWith("Bearer " + junk).statusCode()).isEqualTo(401);
    }

    assertThat(TestServices.KEY_REQUESTS.get() - before).isLessThanOrEqualTo(1);
  }

  private void assertRefused(JWTClaimsSet claims) {
    assertThat(callWith("Bearer " + token(claims, KEY)).statusCode()).isEqualTo(401);
  }

  private HttpResponse<String> callWith(String authorization) {
    return get("/private/orders", "Authorization", authorization);
  }
}
