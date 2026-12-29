package dev.gatelyst.cli.report;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class CountersTest {

  @Test
  void latencyIsRoundedUpToTheNextStep() {
    LatencyHistogram latency = new LatencyHistogram();
    for (int i = 0; i < 98; i++) {
      latency.add(4);
    }
    latency.add(480);
    latency.add(90_000);

    assertThat(latency.limitFor(0.5)).isEqualTo(5);
    assertThat(latency.limitFor(0.99)).isEqualTo(500);
    assertThat(latency.limitFor(1)).isEqualTo(Integer.MAX_VALUE);
    assertThat(new LatencyHistogram(latency.counts()).limitFor(0.99)).isEqualTo(500);
  }

  @Test
  void latencyOnAStepStaysThere() {
    LatencyHistogram latency = new LatencyHistogram();
    latency.add(100);

    assertThat(latency.limitFor(0.99)).isEqualTo(100);
  }

  @Test
  void remembersTheBusiestClientsDuringAFlood() {
    ClientCounter clients = new ClientCounter(100);
    for (int i = 0; i < 10_000; i++) {
      clients.add("flood-" + i);
      if (i % 10 == 0) {
        clients.add("regular");
      }
    }

    assertThat(clients.busiest(1)).containsExactly(Map.entry("regular", 1_000L));
    assertThat(clients.size()).isLessThan(200);
    assertThat(clients.forgotSome()).isTrue();
  }

  @Test
  void equallyBusyClientsKeepAStableOrder() {
    ClientCounter clients = new ClientCounter(10);
    List.of("b", "a", "c", "c").forEach(clients::add);

    assertThat(clients.busiest(3).keySet()).containsExactly("c", "a", "b");
    assertThat(clients.forgotSome()).isFalse();
  }
}
