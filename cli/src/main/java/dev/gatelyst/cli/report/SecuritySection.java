package dev.gatelyst.cli.report;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/** The part of the report about possible attacks. Each one names a harmless reason too. */
final class SecuritySection {

  private static final int ROWS_SHOWN = 10;

  private SecuritySection() {}

  /** @param leftSomeOut true when there was more than the daily files can hold */
  static String render(List<SuspiciousActivity> activities, boolean leftSomeOut) {
    String more = leftSomeOut
        ? "<p>There was more than this report can hold. Quieter activity may be missing.</p>" : "";
    if (activities.isEmpty()) {
      return more + "<p>Nothing stood out. The report only knows a few patterns, so this is no proof that nothing"
          + " happened.</p>";
    }
    Map<Group, List<SuspiciousActivity>> groups = activities.stream().collect(Collectors.groupingBy(
        activity -> new Group(activity.suspicion(), activity.veryLikely()), LinkedHashMap::new, Collectors.toList()));
    return more + groups.entrySet().stream().map(group -> group(group.getKey(), group.getValue()))
        .collect(Collectors.joining());
  }

  private static String group(Group group, List<SuspiciousActivity> activities) {
    Suspicion suspicion = group.suspicion();
    String level = group.veryLikely() ? "<b class=\"likely\">&#9650; Very likely</b>" : "<b>&#9679; Worth a look</b>";
    String more = activities.size() <= ROWS_SHOWN ? ""
        : "<p class=\"scale\">The " + ROWS_SHOWN + " biggest of " + Html.number(activities.size()) + ".</p>";
    return """
        <article>%s<h3>%s</h3><p>It could also be %s</p><p>%s</p>%s%s</article>""".formatted(level, suspicion.title(),
        suspicion.harmless(), suspicion.advice(),
        Html.table(List.of("Address", "Day", "What happened"), activities.stream()
            .limit(ROWS_SHOWN)
            .map(activity -> List.of(activity.client(), activity.day().toString(), activity.details()))), more);
  }

  private record Group(Suspicion suspicion, boolean veryLikely) {}
}
