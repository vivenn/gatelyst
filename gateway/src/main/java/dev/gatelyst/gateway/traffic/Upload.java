package dev.gatelyst.gateway.traffic;

import java.time.Duration;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.http.HttpHeaders;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.http.server.reactive.ServerHttpRequestDecorator;
import reactor.core.publisher.Flux;

/** Watches how long the client takes to send its request. */
final class Upload extends ServerHttpRequestDecorator {

  private final long start = System.nanoTime();
  private volatile Duration duration;

  Upload(ServerHttpRequest request) {
    super(request);
    if (!hasBody(request.getHeaders())) {
      duration = Duration.ZERO;
    }
  }

  @Override
  public Flux<DataBuffer> getBody() {
    return super.getBody().doOnComplete(this::finished);
  }

  boolean isFinished() {
    return duration != null;
  }

  /** True when the client used at most a tenth of the time, so the upstream had the rest. */
  boolean wasQuick(Duration timeout) {
    Duration taken = duration;
    return taken != null && taken.compareTo(timeout.dividedBy(10)) <= 0;
  }

  private void finished() {
    if (duration == null) {
      duration = Duration.ofNanos(System.nanoTime() - start);
    }
  }

  /** In HTTP/1.1 one of these headers announces every body. */
  private static boolean hasBody(HttpHeaders headers) {
    return headers.getContentLength() > 0 || headers.containsHeader(HttpHeaders.TRANSFER_ENCODING);
  }
}
