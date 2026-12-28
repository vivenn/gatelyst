package dev.gatelyst.cli;

import static org.assertj.core.api.Assertions.assertThat;

import dev.gatelyst.core.config.ConfigParser;
import dev.gatelyst.core.config.GatewayConfig;
import dev.gatelyst.core.review.RuleReviewer;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import tools.jackson.dataformat.yaml.YAMLMapper;

/** Measures how good the advice is, on setups with known answers. */
class AiScoreTest {

  private static final int AT_ONCE = 5;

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
    AiSettings settings = AiSettings.from(Arguments.parse(options), System::getenv).orElseThrow();
    List<Result> results = ask(new AiReviewer(settings));

    long problems = results.stream().filter(result -> !result.item().expect().isEmpty()).count();
    long found = results.stream().filter(Result::found).count();
    int falseAlarms = results.stream().mapToInt(result -> result.falseAlarms().size()).sum();
    results.forEach(System.out::println);
    System.out.printf("SCORE %s: found %d of %d problems, %d false alarms in %d setups%n",
        settings.model(), found, problems, falseAlarms, results.size());
  }

  private List<Result> ask(AiReviewer reviewer) throws Exception {
    List<Callable<Result>> questions = new ArrayList<>();
    for (Case item : cases()) {
      questions.add(() -> new Result(item, reviewer.review(config(item), List.of())));
    }
    List<Result> results = new ArrayList<>();
    try (ExecutorService executor = Executors.newFixedThreadPool(AT_ONCE)) {
      for (Future<Result> answer : executor.invokeAll(questions)) {
        results.add(answer.get());
      }
    }
    return results;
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
