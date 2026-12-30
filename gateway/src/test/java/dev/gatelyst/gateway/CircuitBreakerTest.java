package dev.gatelyst.gateway;

import static dev.gatelyst.gateway.TestServices.STATUS;
import static dev.gatelyst.gateway.TestServices.STATUS_REQUESTS;
import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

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
    callUntilPaused("/status");
    int before = STATUS_REQUESTS.get();

    var refused = get("/status");

    assertThat(refused.statusCode()).isEqualTo(503);
    assertThat(refused.body()).contains("\"status\":503").doesNotContain("circuit breaker");
    assertThat(STATUS_REQUESTS.get()).isEqualTo(before);

    STATUS.set(200);
    awaitStatus("/status", 200);
  }

  @Test
  void oneGoodAnswerIsEnoughForAQuietRoute() throws Exception {
    STATUS.set(503);
    callUntilPaused("/status");
    STATUS.set(200);

    for (int i = 0; i < 4; i++) {
      Thread.sleep(600);
      assertThat(get("/status").statusCode()).isEqualTo(200);
    }
  }

  @Test
  void oneBadTrialCannotKeepAHealthyUpstreamPaused() throws Exception {
    STATUS.set(503);
    callUntilPaused("/status");
    Thread.sleep(600);
    assertThat(get("/status").body()).isEqualTo("from upstream");

    STATUS.set(200);

    assertThat(get("/status").statusCode()).isEqualTo(200);
    assertThat(get("/status").statusCode()).isEqualTo(200);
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
    callUntilPaused("/status");

    assertThat(get("/open").statusCode()).isEqualTo(200);
  }

  @Test
  void slowUploadsCannotCutOffTheUpstream() throws Exception {
    List<Socket> uploads = new ArrayList<>();
    for (int i = 0; i < 40; i++) {
      uploads.add(send("POST /status HTTP/1.1\r\nHost: x\r\nContent-Length: 100\r\n\r\nonly a little"));
    }
    try {
      for (Socket upload : uploads) {
        assertThat(firstLine(upload)).contains("408");
      }
      assertThat(get("/status").statusCode()).isEqualTo(200);
    } finally {
      closeAll(uploads);
    }
  }

  @Test
  void clientsThatStopReadingCannotKeepTheUpstreamPaused() throws Exception {
    STATUS.set(503);
    callUntilPaused("/big");
    STATUS.set(200);
    Thread.sleep(600);
    List<Socket> stuck = new ArrayList<>();
    try {
      for (int i = 0; i < 3; i++) {
        stuck.add(send("GET /big HTTP/1.1\r\nHost: x\r\n\r\n"));
      }
      for (Socket client : stuck) {
        assertThat(firstLine(client)).contains("200");
      }

      assertThat(statusOf("/big")).contains("200");
    } finally {
      closeAll(stuck);
    }
  }

  @ParameterizedTest
  @ValueSource(ints = {450, 800})
  void slowlyFinishedUploadsCannotCutOffTheUpstream(int uploadMillis) throws Exception {
    List<Socket> uploads = startUploads("/upload", 40);
    try {
      Thread.sleep(uploadMillis);
      for (Socket upload : uploads) {
        upload.getOutputStream().write("rest".getBytes(StandardCharsets.US_ASCII));
      }
      for (Socket upload : uploads) {
        assertThat(firstLine(upload)).contains("408");
      }

      assertThat(get("/upload").statusCode()).isEqualTo(200);
    } finally {
      closeAll(uploads);
    }
  }

  @Test
  void brokenUploadsCannotCutOffTheUpstream() throws Exception {
    List<Socket> uploads = startUploads("/upload", 40);
    Thread.sleep(200);
    for (Socket upload : uploads) {
      upload.setSoLinger(true, 0);
    }
    closeAll(uploads);
    Thread.sleep(200);

    assertThat(get("/upload").statusCode()).isEqualTo(200);
  }

  @Test
  void uploadsTheUpstreamGaveUpOnCannotCutItOff() throws Exception {
    List<Socket> uploads = startUploads("/impatient", 40);
    try {
      for (Socket upload : uploads) {
        assertThat(firstLine(upload)).containsAnyOf("408", "502");
      }

      assertThat(get("/impatient").statusCode()).isEqualTo(200);
    } finally {
      closeAll(uploads);
    }
  }

  @Test
  void unfinishedUploadsCannotKeepTheUpstreamPaused() throws Exception {
    STATUS.set(503);
    callUntilPaused("/upload");
    STATUS.set(200);
    Thread.sleep(550);
    List<Socket> uploads = startUploads("/upload", 3);
    try {
      Thread.sleep(150);

      assertThat(get("/upload").statusCode()).isEqualTo(200);
    } finally {
      closeAll(uploads);
    }
  }

  private List<Socket> startUploads(String path, int count) throws IOException {
    List<Socket> uploads = new ArrayList<>();
    for (int i = 0; i < count; i++) {
      uploads.add(send("POST " + path + " HTTP/1.1\r\nHost: x\r\nContent-Length: 8\r\n\r\npart"));
    }
    return uploads;
  }

  private void callUntilPaused(String path) {
    for (int i = 0; i < 500; i++) {
      if (get(path).body().contains("Service Unavailable")) {
        return;
      }
    }
    throw new AssertionError("the upstream was never paused");
  }

  private String statusOf(String path) throws IOException {
    try (Socket client = send("GET " + path + " HTTP/1.1\r\nHost: x\r\n\r\n")) {
      return firstLine(client);
    }
  }

  private Socket send(String request) throws IOException {
    Socket socket = new Socket("127.0.0.1", port);
    socket.setSoTimeout(5_000);
    socket.getOutputStream().write(request.getBytes(StandardCharsets.US_ASCII));
    return socket;
  }

  private static String firstLine(Socket socket) throws IOException {
    StringBuilder line = new StringBuilder();
    for (int c = socket.getInputStream().read(); c != '\r' && c != -1; c = socket.getInputStream().read()) {
      line.append((char) c);
    }
    return line.toString();
  }

  private static void closeAll(List<Socket> sockets) throws IOException {
    for (Socket socket : sockets) {
      socket.close();
    }
  }

  private void callStatus(int times) {
    for (int i = 0; i < times; i++) {
      get("/status");
    }
  }
}
