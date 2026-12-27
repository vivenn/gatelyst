package dev.gatelyst.gateway;

import static dev.gatelyst.gateway.TestServices.STATUS;
import static dev.gatelyst.gateway.TestServices.STATUS_REQUESTS;
import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class CircuitBreakerTest extends GatewayTestSupport {

  @AfterEach
  void repairTheUpstream() {
    STATUS.set(200);
    awaitStatus("/status", 200);
  }

  @Test
  void pausesAnUpstreamThatIsDownAndTriesAgainLater() {
    STATUS.set(503);
    assertThat(get("/status").body()).isEqualTo("from upstream");
    callStatus(30);
    int before = STATUS_REQUESTS.get();

    var refused = get("/status");

    assertThat(refused.statusCode()).isEqualTo(503);
    assertThat(refused.body()).contains("\"status\":503").doesNotContain("circuit breaker");
    assertThat(STATUS_REQUESTS.get()).isEqualTo(before);

    STATUS.set(200);
    awaitStatus("/status", 200);
  }

  @Test
  void ordinaryErrorsDoNotCutOffTheUpstream() {
    STATUS.set(500);
    int before = STATUS_REQUESTS.get();

    callStatus(30);

    assertThat(STATUS_REQUESTS.get() - before).isEqualTo(30);
  }

  @Test
  void otherRoutesKeepWorking() {
    STATUS.set(503);
    callStatus(30);

    assertThat(get("/open").statusCode()).isEqualTo(200);
  }

  private void callStatus(int times) {
    for (int i = 0; i < times; i++) {
      get("/status");
    }
  }
}
