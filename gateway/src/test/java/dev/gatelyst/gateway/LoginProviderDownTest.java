package dev.gatelyst.gateway;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.TestPropertySource;

/** The extra property gives this test its own gateway, because a running one keeps the keys it fetched. */
@TestPropertySource(properties = "test.own-gateway=true")
class LoginProviderDownTest extends GatewayTestSupport {

  @BeforeEach
  void breakTheLoginProvider() {
    TestServices.keysAvailable(false);
  }

  @AfterEach
  void repairTheLoginProvider() {
    TestServices.keysAvailable(true);
  }

  @Test
  void failsClosedWithoutBlamingTheClient() {
    String token = TestServices.token(TestServices.validClaims().build(), TestServices.KEY);

    assertThat(get("/private/orders", "Authorization", "Bearer " + token).statusCode()).isEqualTo(503);
    assertThat(get("/open").statusCode()).isEqualTo(200);
  }
}
