package dev.gatelyst.core.review;

import static org.assertj.core.api.Assertions.assertThat;

import dev.gatelyst.core.config.GatewayConfig;
import java.util.List;
import org.junit.jupiter.api.Test;

class RuleReviewerTest {

  @Test
  void returnsTheFindingsOfEveryRuleMostUrgentFirst() {
    Rule low = config -> List.of(new Finding("X1", Severity.LOW, "a", "problem", "fix"));
    Rule high = config -> List.of(new Finding("X2", Severity.HIGH, "b", "problem", "fix"));

    var findings = new RuleReviewer(List.of(low, high)).review(new GatewayConfig(List.of()));

    assertThat(findings).extracting(Finding::ruleId).containsExactly("X2", "X1");
  }
}
