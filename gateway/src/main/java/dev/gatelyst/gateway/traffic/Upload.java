package dev.gatelyst.gateway.traffic;

import java.time.Duration;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.http.server.reactive.ServerHttpRequestDecorator;
import reactor.core.publisher.Flux;

/** Watches the request body, to tell a slow or broken client from a slow or broken upstream. */
final class Upload extends ServerHttpRequestDecorator {

  private enum State { RUNNING, FINISHED, BROKEN }

  private volatile State state = State.RUNNING;
  private volatile long finishedAt;

  Upload(ServerHttpRequest request) {
    super(request);
  }

  @Override
  public Flux<DataBuffer> getBody() {
    return super.getBody()
        .doOnComplete(this::finished)
        .doOnError(error -> state = State.BROKEN);
  }

  boolean isRunning() {
    return state == State.RUNNING;
  }

  boolean isBroken() {
    return state == State.BROKEN;
  }

  /** The upstream is only to blame for a timeout if it had at least half of the time for itself. */
  boolean leftEnoughTime(Duration timeout) {
    return state == State.FINISHED && System.nanoTime() - finishedAt >= timeout.toNanos() / 2;
  }

  private void finished() {
    finishedAt = System.nanoTime();
    state = State.FINISHED;
  }
}
