package dev.gatelyst.gateway.traffic;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;

class UploadTest {

  private static final Duration TIMEOUT = Duration.ofSeconds(1);

  @Test
  void aRequestWithoutABodyIsNeverTheClientsFault() {
    assertThat(new Upload(MockServerHttpRequest.get("/").build()).wasQuick(TIMEOUT)).isTrue();
  }

  @Test
  void aBodyIsNotFinishedUntilItWasRead() {
    var withLength = MockServerHttpRequest.post("/").header("Content-Length", "4").body("body");
    var chunked = MockServerHttpRequest.post("/").header("Transfer-Encoding", "chunked").body("body");

    assertThat(new Upload(withLength).isFinished()).isFalse();
    assertThat(new Upload(chunked).isFinished()).isFalse();
  }
}
