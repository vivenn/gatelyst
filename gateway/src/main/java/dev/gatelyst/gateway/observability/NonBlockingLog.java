package dev.gatelyst.gateway.observability;

import ch.qos.logback.classic.AsyncAppender;
import ch.qos.logback.classic.spi.ILoggingEvent;
import java.util.concurrent.atomic.LongAdder;

/**
 * Hands log lines to another thread, so a slow disk or log system never holds up requests. When the queue is full,
 * new lines are dropped and counted: answering requests matters more than logging them.
 */
public final class NonBlockingLog extends AsyncAppender {

  static final String NAME = "NON_BLOCKING";
  private static final int QUEUE_SIZE = 8_192;
  /** Several threads can pass the check at once. This much space makes sure that no line is lost uncounted. */
  private static final int RESERVE = 256;

  private final LongAdder droppedLines = new LongAdder();

  public NonBlockingLog() {
    setQueueSize(QUEUE_SIZE);
    setDiscardingThreshold(0);
    setNeverBlock(true);
  }

  @Override
  protected void append(ILoggingEvent line) {
    if (getRemainingCapacity() < RESERVE) {
      droppedLines.increment();
    } else {
      super.append(line);
    }
  }

  long droppedLines() {
    return droppedLines.sum();
  }
}
