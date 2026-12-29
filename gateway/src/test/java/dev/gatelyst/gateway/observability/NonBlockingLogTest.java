package dev.gatelyst.gateway.observability;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.LoggerContext;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.classic.spi.LoggingEvent;
import ch.qos.logback.core.AppenderBase;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.slf4j.LoggerFactory;

class NonBlockingLogTest {

  private static final int LINES = 20_000;

  private final LoggerContext context = (LoggerContext) LoggerFactory.getILoggerFactory();
  private final CountDownLatch stuck = new CountDownLatch(1);
  private final AtomicInteger written = new AtomicInteger();

  @Test
  @Timeout(10)
  void aStuckOutputHoldsUpNobodyAndEveryLostLineIsCounted() {
    NonBlockingLog log = startLog();

    IntStream.range(0, LINES).parallel().forEach(i -> log.doAppend(line()));

    assertThat(log.droppedLines()).isPositive();
    stuck.countDown();
    await().untilAsserted(() -> assertThat(written.get() + log.droppedLines()).isEqualTo(LINES));
    log.stop();
  }

  private NonBlockingLog startLog() {
    var output = new AppenderBase<ILoggingEvent>() {
      @Override
      protected void append(ILoggingEvent line) {
        try {
          stuck.await();
          written.incrementAndGet();
        } catch (InterruptedException e) {
          Thread.currentThread().interrupt();
        }
      }
    };
    output.setContext(context);
    output.start();
    NonBlockingLog log = new NonBlockingLog();
    log.setContext(context);
    log.addAppender(output);
    log.start();
    return log;
  }

  private LoggingEvent line() {
    return new LoggingEvent("test", context.getLogger("test"), Level.INFO, "request", null, null);
  }
}
