package dev.gatelyst.gateway;

import static dev.gatelyst.gateway.TestServices.tokenFor;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.TestPropertySource;

@TestPropertySource(properties = "gatelyst.redis-uri=redis://127.0.0.1:1")
class RedisDownTest extends GatewayTestSupport {

  @Test
  void stillStartsAndStillLimits() {
    var statuses = IntStream.range(0, 7)
        .map(i -> get("/limited/orders", "Authorization", tokenFor("ann")).statusCode())
        .boxed().toList();

    assertThat(statuses).containsExactly(200, 200, 200, 200, 200, 429, 429);
  }
}
