package dev.gatelyst.gateway;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.TestPropertySource;

class ClientAddressTest {

  @Nested
  class DirectClient extends GatewayTestSupport {

    @Test
    void cannotFakeItsAddress() {
      var response = get("/open", "X-Forwarded-For", "6.6.6.6", "X-Forwarded-Proto", "https", "Forwarded", "for=6.6.6.6");

      assertThat(response.body()).contains("for=[127.0.0.1] proto=[http] forwarded=null");
    }

    @Test
    void cannotFakeItsAddressThroughOtherHeaders() {
      var response = get("/open", "X-Real-IP", "6.6.6.6", "CF-Connecting-IP", "6.6.6.6", "X-Forwarded-Port", "1");

      assertThat(response.body()).contains("port=null realIp=null cdnIp=null");
    }
  }

  @Nested
  @TestPropertySource(properties = "gatelyst.trusted-proxies=127.0.0.0/8,10.0.0.0/8")
  class BehindALoadBalancer extends GatewayTestSupport {

    @Test
    void passesOnTheRealClient() {
      var response = get("/open", "X-Forwarded-For", "203.0.113.7", "X-Forwarded-Proto", "https");

      assertThat(response.body()).contains("for=[203.0.113.7, 127.0.0.1] proto=[https]");
    }

    @Test
    void dropsAddressesTheClientAddedItself() {
      assertThat(get("/open", "X-Forwarded-For", "6.6.6.6, 203.0.113.7, 10.0.0.5").body())
          .contains("for=[203.0.113.7, 10.0.0.5, 127.0.0.1]");
    }

    @Test
    void sendsTheClientAddressInOneHeaderOnly() {
      assertThat(get("/open", "X-Forwarded-For", "203.0.113.7", "X-Real-IP", "6.6.6.6").body())
          .contains("for=[203.0.113.7, 127.0.0.1]", "realIp=null");
    }

    @Test
    void ignoresValuesThatAreNotAddresses() {
      assertThat(get("/open", "X-Forwarded-For", "evil.example.com").body()).contains("for=[127.0.0.1]");
    }
  }
}
