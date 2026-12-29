package dev.gatelyst.cli.report;

import java.util.Comparator;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** The part of the report about possible attacks. Each one names a harmless reason too. */
final class SecuritySection {

  private static final int ROWS_SHOWN = 10;

  private SecuritySection() {}

  static String render(List<SuspiciousActivity> activities) {
    String groups = Stream.of(true, false)
        .flatMap(veryLikely -> Stream.of(Suspicion.values())
            .map(suspicion -> group(suspicion, veryLikely, activities.stream()
                .filter(activity -> activity.suspicion() == suspicion && activity.veryLikely() == veryLikely).toList())))
        .collect(Collectors.joining());
    return groups.isEmpty()
        ? "<p>Nothing stood out. The report only knows a few patterns, so this is no proof that nothing happened.</p>"
        : groups;
  }

  private static String group(Suspicion suspicion, boolean veryLikely, List<SuspiciousActivity> activities) {
    if (activities.isEmpty()) {
      return "";
    }
    String level = veryLikely ? "<b class=\"likely\">&#9650; Very likely</b>" : "<b>&#9679; Worth a look</b>";
    String more = activities.size() <= ROWS_SHOWN ? ""
        : "<p class=\"scale\">The " + ROWS_SHOWN + " biggest of " + Html.number(activities.size()) + ".</p>";
    return """
        <article>%s<h3>%s</h3><p>It could also be %s</p><p>%s</p>%s%s</article>""".formatted(level, suspicion.title(),
        suspicion.harmless(), suspicion.advice(),
        Html.table(List.of("Address", "Day", "What happened"), activities.stream()
            .sorted(Comparator.comparingLong(SuspiciousActivity::requests).reversed())
            .limit(ROWS_SHOWN)
            .map(activity -> List.of(activity.client(), activity.day().toString(), activity.details()))), more);
  }
}
