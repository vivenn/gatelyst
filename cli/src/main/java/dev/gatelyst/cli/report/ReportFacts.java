package dev.gatelyst.cli.report;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * The numbers of a report in a form that can be given to an AI: calculated and rounded, with "client 1" and "route 1"
 * in place of addresses and route names. Addresses are personal, and a name could hold instructions for the AI.
 */
public final class ReportFacts {

  private static final int ROUTES = 40;
  private static final int SUSPICIOUS = 20;
  private static final Pattern ALIAS = Pattern.compile("(?i)\\b(route|client) \\d+\\b");
  private static final Pattern NUMBER = Pattern.compile("(\\d+(?:,\\d{3})*(?:\\.\\d+)?)(%| percent|:\\d{2})?");

  private final Map<String, String> aliases = new HashMap<>();
  private final Map<String, Object> facts = new LinkedHashMap<>();
  private final Set<Number> known;

  public ReportFacts(Traffic now, Optional<Traffic> before) {
    String unit = now.days() == 1 ? "hour" : "day";
    facts.put("period", now.days() == 1 ? "1 day" : now.days() + " days");
    facts.put("daysWithData", now.daysWithData());
    facts.put("failedMeans", "no answer, or status 500 or above");
    facts.put("total", total(now));
    before.ifPresent(earlier -> {
      facts.put("daysWithDataBefore", earlier.daysWithData());
      facts.put("totalBefore", total(earlier));
    });
    facts.put("requestsPer" + capital(unit), perColumn(now, now.requestsPerColumn()));
    facts.put("failedPer" + capital(unit), perColumn(now, now.failures()));
    facts.put("routes", now.routes().entrySet().stream()
        .sorted(Comparator.comparingLong((Map.Entry<String, RouteSummary> route) -> route.getValue().failed())
            .thenComparingLong(route -> route.getValue().requests()).reversed())
        .limit(ROUTES)
        .map(route -> route(route.getKey(), route.getValue(), now, before))
        .toList());
    facts.put("routesLeftOut", Math.max(0, now.routes().size() - ROUTES));
    facts.put("suspicious", now.suspicious().stream().limit(SUSPICIOUS).map(this::suspicious).toList());
    facts.put("suspiciousLeftOut", Math.max(0, now.suspicious().size() - SUSPICIOUS));
    known = numbers(facts.toString()).collect(Collectors.toSet());
  }

  private static Map<String, Object> total(Traffic traffic) {
    return Map.of("requests", Html.number(traffic.requests()), "failed", Html.number(traffic.failed()),
        "failedShare", Html.share(traffic.failed(), traffic.requests()));
  }

  private static Map<String, String> perColumn(Traffic traffic, List<Long> values) {
    Map<String, String> named = new LinkedHashMap<>();
    for (int column = 0; column < values.size(); column++) {
      named.put(traffic.columns().get(column), Html.number(values.get(column)));
    }
    return named;
  }

  private Map<String, Object> route(String name, RouteSummary route, Traffic now, Optional<Traffic> before) {
    Map<String, Object> facts = new LinkedHashMap<>();
    facts.put("route", name.equals(HtmlReport.NO_ROUTE) ? "requests that matched no route" : alias("route", name));
    facts.putAll(numbers(route));
    if (route.failed() > 0) {
      facts.put("mostFailuresAt", now.columns().get(route.failures().indexOf(Collections.max(route.failures()))));
    }
    before.map(earlier -> earlier.routes().get(name)).ifPresent(earlier -> facts.put("before", numbers(earlier)));
    return facts;
  }

  private static Map<String, Object> numbers(RouteSummary route) {
    LatencyHistogram latency = new LatencyHistogram(route.latency());
    Map<String, Object> numbers = new LinkedHashMap<>();
    numbers.put("requests", Html.number(route.requests()));
    numbers.put("failed", Html.number(route.failed()));
    numbers.put("failedShare", Html.share(route.failed(), route.requests()));
    numbers.put("requestsByStatus", route.statuses().entrySet().stream()
        .collect(Collectors.toMap(status -> status.getKey().toString(), status -> Html.number(status.getValue()))));
    numbers.put("50% took up to", Html.duration(latency.limitFor(0.5)));
    numbers.put("99% took up to", Html.duration(latency.limitFor(0.99)));
    return numbers;
  }

  private Map<String, Object> suspicious(SuspiciousActivity activity) {
    boolean oneClient = activity.suspicion() != Suspicion.SPREAD_PASSWORD_GUESSING;
    return Map.of("pattern", activity.suspicion().title(),
        "howSure", activity.veryLikely() ? "very likely" : "worth a look",
        "couldAlsoBe", activity.suspicion().harmless(),
        "who", oneClient ? alias("client", activity.client()) : activity.client(),
        "whatHappened", activity.details());
  }

  private String alias(String kind, String realName) {
    return aliases.entrySet().stream()
        .filter(alias -> alias.getKey().startsWith(kind) && alias.getValue().equals(realName))
        .map(Map.Entry::getKey)
        .findFirst()
        .orElseGet(() -> {
          String alias = kind + " " + (1 + aliases.keySet().stream().filter(other -> other.startsWith(kind)).count());
          aliases.put(alias, realName);
          return alias;
        });
  }

  public Map<String, Object> facts() {
    return Collections.unmodifiableMap(facts);
  }

  public String withRealNames(String text) {
    return ALIAS.matcher(text).replaceAll(match ->
        Matcher.quoteReplacement(aliases.getOrDefault(match.group().toLowerCase(Locale.ROOT), match.group())));
  }

  /**
   * Accepts a number that was rounded further, such as 8.6% for 8.61%. A percentage only matches a percentage and a time
   * only a time, because otherwise 18:00 would make every "18%" look right.
   */
  public List<String> unknownNumbers(String text) {
    return numbers(ALIAS.matcher(text).replaceAll(""))
        .filter(number -> known.stream().noneMatch(number::isRounded))
        .map(Number::toString)
        .distinct()
        .toList();
  }

  private static Stream<Number> numbers(String text) {
    return NUMBER.matcher(text).results().map(match -> new Number(new BigDecimal(match.group(1).replace(",", "")),
        match.group(2) == null ? "" : match.group(2).strip().replace("percent", "%")));
  }

  /** @param kind {@code %}, the minutes of a time such as {@code :00}, or empty */
  private record Number(BigDecimal value, String kind) {

    boolean isRounded(Number exact) {
      return kind.equals(exact.kind) && exact.value.setScale(value.scale(), RoundingMode.HALF_UP).compareTo(value) == 0;
    }

    @Override
    public String toString() {
      return value.toPlainString() + kind;
    }
  }

  private static String capital(String word) {
    return word.substring(0, 1).toUpperCase(Locale.ROOT) + word.substring(1);
  }
}
