package dev.gatelyst.cli;

import dev.gatelyst.core.review.Finding;
import dev.gatelyst.core.review.Severity;

/** The least urgent finding that makes the check fail. */
enum FailOn {
  HIGH, MEDIUM, LOW, NEVER;

  boolean includes(Finding finding) {
    return this != NEVER && finding.severity().compareTo(Severity.valueOf(name())) <= 0;
  }
}
