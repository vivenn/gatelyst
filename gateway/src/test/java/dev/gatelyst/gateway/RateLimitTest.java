package dev.gatelyst.gateway;

import static dev.gatelyst.gateway.TestServices.tokenFor;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.TestPropertySource;

@TestPropertySource(properties = "gatelyst.trusted-proxies=127.0.0.0/8")
class RateLimitTest extends GatewayTestSupport {

  @Test
  void refusesRequestsAboveTheLimit() {
    for (int i = 0; i < 5; i++) {
      assertThat(callAs("ann")).isEqualTo(200);
    }

    var refused = get("/limited/orders", "Authorization", tokenFor("ann"));

    assertThat(refused.statusCode()).isEqualTo(429);
    assertThat(refused.headers().firstValueAsLong("Retry-After").orElseThrow()).isBetween(600L, 721L);
  }

  @Test
  void countsEachUserSeparately() {
    IntStream.range(0, 6).forEach(i -> callAs("greedy"));

    assertThat(callAs("greedy")).isEqualTo(429);
    assertThat(callAs("patient")).isEqualTo(200);
  }

  @Test
  void countsByAddressWithoutALogin() {
    assertThat(callFrom("203.0.113.1")).isEqualTo(200);
    assertThat(callFrom("203.0.113.1")).isEqualTo(200);
    assertThat(callFrom("203.0.113.1")).isEqualTo(429);
    assertThat(callFrom("203.0.113.2")).isEqualTo(200);
  }

  @Test
  void countsOneIpv6NetworkAsOneClient() {
    assertThat(callFrom("2001:db8:1:2::1")).isEqualTo(200);
    assertThat(callFrom("2001:db8:1:2::2")).isEqualTo(200);
    assertThat(callFrom("2001:db8:1:2:aaaa::3")).isEqualTo(429);
    assertThat(callFrom("2001:db8:1:3::1")).isEqualTo(200);
  }

  @Test
  void isExactWhenRequestsArriveTogether() throws Exception {
    Callable<Integer> call = () -> callAs("burst");
    try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
      List<Future<Integer>> answers = pool.invokeAll(IntStream.range(0, 60).mapToObj(i -> call).toList());

      assertThat(answers.stream().map(RateLimitTest::result).filter(status -> status == 200)).hasSize(5);
    }
  }

  private int callAs(String user) {
    return get("/limited/orders", "Authorization", tokenFor(user)).statusCode();
  }

  private int callFrom(String address) {
    return get("/limited-open", "X-Forwarded-For", address).statusCode();
  }

  private static int result(Future<Integer> future) {
    try {
      return future.get();
    } catch (InterruptedException | ExecutionException e) {
      throw new IllegalStateException(e);
    }
  }
}
