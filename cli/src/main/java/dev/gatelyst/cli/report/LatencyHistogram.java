package dev.gatelyst.cli.report;

import java.util.Arrays;
import java.util.List;

/** Counts durations in fixed steps, so the days of a month can be added up without keeping every request. */
public final class LatencyHistogram {

  /** Upper limits in milliseconds. One last step holds everything slower. */
  private static final int[] LIMITS = {1, 2, 3, 5, 7, 10, 15, 20, 30, 50, 70, 100, 150, 200, 300, 500, 700, 1_000, 1_500,
      2_000, 3_000, 5_000, 7_000, 10_000, 15_000, 20_000, 30_000, 60_000};

  private final long[] counts;

  public LatencyHistogram() {
    this.counts = new long[LIMITS.length + 1];
  }

  public LatencyHistogram(List<Long> counts) {
    this.counts = Arrays.copyOf(counts.stream().mapToLong(Long::longValue).toArray(), LIMITS.length + 1);
  }

  void add(long milliseconds) {
    int step = Arrays.binarySearch(LIMITS, (int) Math.min(milliseconds, Integer.MAX_VALUE));
    counts[step >= 0 ? step : -step - 1]++;
  }

  void add(List<Long> moreCounts) {
    for (int step = 0; step < Math.min(counts.length, moreCounts.size()); step++) {
      counts[step] += moreCounts.get(step);
    }
  }

  /** At least this share of the requests took no longer than the result. The largest number means "over a minute". */
  public int limitFor(double share) {
    long wanted = (long) Math.ceil(share * Arrays.stream(counts).sum());
    long seen = 0;
    for (int step = 0; step < LIMITS.length; step++) {
      seen += counts[step];
      if (seen >= wanted) {
        return LIMITS[step];
      }
    }
    return Integer.MAX_VALUE;
  }

  List<Long> counts() {
    return Arrays.stream(counts).boxed().toList();
  }
}
