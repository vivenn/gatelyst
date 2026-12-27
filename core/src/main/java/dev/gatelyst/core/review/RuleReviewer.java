package dev.gatelyst.core.review;

import dev.gatelyst.core.config.GatewayConfig;
import dev.gatelyst.core.review.rules.StandardRules;
import java.util.Comparator;
import java.util.List;

/** Runs every rule and returns the findings, most urgent first. */
public final class RuleReviewer {

  private static final Comparator<Finding> MOST_URGENT_FIRST =
      Comparator.comparing(Finding::severity).thenComparing(Finding::routeId).thenComparing(Finding::ruleId);

  private final List<Rule> rules;

  public RuleReviewer(List<Rule> rules) {
    this.rules = List.copyOf(rules);
  }

  public static RuleReviewer withStandardRules() {
    return new RuleReviewer(StandardRules.all());
  }

  public List<Finding> review(GatewayConfig config) {
    return rules.stream()
        .flatMap(rule -> rule.check(config).stream())
        .sorted(MOST_URGENT_FIRST)
        .toList();
  }
}
