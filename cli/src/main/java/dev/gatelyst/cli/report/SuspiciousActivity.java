package dev.gatelyst.cli.report;

import java.time.LocalDate;
import java.util.Comparator;

/**
 * Something in one day of traffic that could be an attack.
 *
 * @param veryLikely false when it is only worth a look
 * @param client the address, or a description when it was more than one
 * @param requests how many requests belong to it
 */
public record SuspiciousActivity(LocalDate day, Suspicion suspicion, boolean veryLikely, String client, long requests,
    String details) {

  /** A private file that anyone can read is rarely asked for, so it must not depend on the number of requests. */
  static final Comparator<SuspiciousActivity> MOST_IMPORTANT_FIRST = Comparator
      .comparing((SuspiciousActivity activity) -> activity.suspicion() == Suspicion.EXPOSED_FILE)
      .thenComparing(SuspiciousActivity::veryLikely)
      .thenComparing(SuspiciousActivity::requests)
      .reversed()
      .thenComparing(SuspiciousActivity::client);
}
