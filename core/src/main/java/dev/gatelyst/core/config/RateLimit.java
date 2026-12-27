package dev.gatelyst.core.config;

import java.time.Duration;

/** How many requests one client may send in a period. */
public record RateLimit(long requests, Duration per) {

  boolean isUsable() {
    return requests > 0 && per != null && per.isPositive();
  }
}
