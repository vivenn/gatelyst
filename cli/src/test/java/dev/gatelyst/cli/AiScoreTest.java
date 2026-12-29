package dev.gatelyst.cli;

import static org.assertj.core.api.Assertions.assertThat;

import dev.gatelyst.core.config.ConfigParser;
import dev.gatelyst.core.config.GatewayConfig;
import dev.gatelyst.core.review.RuleReviewer;
import java.io.IOException;
import java.io.InputStream;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import tools.jackson.dataformat.yaml.YAMLMapper;

/** Measures how good the advice is, on setups with known answers. */
class AiScoreTest {

  private static final int ATTEMPTS = 3;
  private static final Duration PAUSE = Duration.ofSeconds(6);
  private static final Duration ANSWER_TIMEOUT = Duration.ofMinutes(1);

  private final YAMLMapper yaml = new YAMLMapper();

  @Test
  void everyCaseIsValidAndInvisibleToTheRules() throws IOException {
    List<Case> cases = cases();

    assertThat(cases).hasSize(30);
    for (Case item : cases) {
      GatewayConfig config = config(item);
      assertThat(RuleReviewer.withStandardRules().review(config)).as(item.name()).isEmpty();
      assertThat(config.routes()).as(item.name()).extracting("id").containsAll(item.expect());
    }
  }

  /** Costs money, so it only runs when asked. CONTRIBUTING.md says how. */
  @Test
  @EnabledIfEnvironmentVariable(named = "GATELYST_AI_SCORE", matches = ".+")
  void score() throws Exception {
    String[] options = ("check cases " + System.getenv("GATELYST_AI_SCORE")).split(" ");
    Arguments arguments = Arguments.parse(options);
    AiSettings settings = AiSettings.from(arguments.ai(), arguments.aiUrl(), arguments.aiModel(), System::getenv).orElseThrow();
    AiReviewer reviewer = new AiReviewer(new AiClient(settings, ANSWER_TIMEOUT));
    int problems = 0;
    int found = 0;
    int falseAlarms = 0;
    int unanswered = 0;
    for (Case item : cases()) {
      Optional<List<Advice>> advice = ask(reviewer, config(item));
      if (advice.isEmpty()) {
        unanswered++;
        System.out.println("NO ANSWER    " + item.name());
        continue;
      }
      Result result = new Result(item, advice.get());
      problems += item.expect().isEmpty() ? 0 : 1;
      found += result.found() ? 1 : 0;
      falseAlarms += result.falseAlarms().size();
      System.out.println(result);
    }
    System.out.printf("SCORE %s: found %d of %d problems, %d false alarms, %d of %d setups without an answer%n",
        settings.model(), found, problems, falseAlarms, unanswered, cases().size());
  }

  /** Goes slowly and tries again, because free plans allow few requests and busy providers refuse some. */
  private static Optional<List<Advice>> ask(AiReviewer reviewer, GatewayConfig config) throws InterruptedException {
    for (int attempt = 1; attempt <= ATTEMPTS; attempt++) {
      Thread.sleep(PAUSE.multipliedBy(attempt));
      try {
        return Optional.of(reviewer.review(config));
      } catch (AiUnavailableException e) {
        System.out.println("  attempt " + attempt + ": " + e.getMessage());
      }
    }
    return Optional.empty();
  }

  private List<Case> cases() throws IOException {
    try (InputStream file = getClass().getResourceAsStream("/ai-cases.yml")) {
      return List.of(yaml.readValue(file, Case[].class));
    }
  }

  private GatewayConfig config(Case item) {
    return new ConfigParser().parse(yaml.writeValueAsString(Map.of("routes", item.routes())));
  }

  private record Case(String name, List<String> expect, List<Map<String, Object>> routes) {}

  private record Result(Case item, List<Advice> advice) {

    boolean found() {
      return advice.stream().map(Advice::routeId).anyMatch(item.expect()::contains);
    }

    Set<String> falseAlarms() {
      Set<String> routes = new TreeSet<>(advice.stream().map(Advice::routeId).toList());
      item.expect().forEach(routes::remove);
      return routes;
    }

    @Override
    public String toString() {
      String outcome = !item.expect().isEmpty() && !found() ? "MISSED" : falseAlarms().isEmpty() ? "ok" : "FALSE ALARM";
      return "%-12s %s %s".formatted(outcome, item.name(), advice);
    }
  }
}
