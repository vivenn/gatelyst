package dev.gatelyst.cli.report;

import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.IntPredicate;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;

/** The report as one web page without scripts or outside files, so it can be opened anywhere and sent around. */
public final class HtmlReport {

  private static final String NO_ROUTE = "none";
  private static final int CLIENTS_SHOWN = 10;
  private static final Map<Integer, String> MEANINGS = Map.ofEntries(
      Map.entry(400, "The gateway or the service did not accept the request"),
      Map.entry(401, "No valid login"),
      Map.entry(403, "Logged in, but not allowed"),
      Map.entry(404, "Nothing there"),
      Map.entry(408, "The client sent its request too slowly"),
      Map.entry(429, "Over the rate limit"),
      Map.entry(499, "The client left before the answer"),
      Map.entry(500, "The service had an error"),
      Map.entry(502, "The service could not be reached, or broke off"),
      Map.entry(503, "Calls were paused because the service kept failing, or the service was overloaded"),
      Map.entry(504, "The service took longer than the timeout"));

  public String render(DaySummary day) {
    return PAGE.formatted(day.day(), day.day(), escape(day.zone()), tiles(day),
        chart("Requests per hour", "requests", day.requestsPerHour()),
        chart("Failed requests per hour", "failed", failedPerHour(day)),
        hourTable(day), routeTable(day),
        statusTable(day, status -> status >= 500, "No request failed."),
        statusTable(day, status -> status >= 400 && status < 500, "No request was refused."),
        clientTable(day));
  }

  private static String tiles(DaySummary day) {
    return tile("Requests", number(day.requests()))
        + tile("Answered without failure", share(day.requests() - day.failed(), day.requests()))
        + tile("Failed", number(day.failed()))
        + tile("Client addresses", (day.moreClients() ? "over " : "") + number(day.clients()));
  }

  private static String tile(String label, String value) {
    return "<div class=\"tile\"><span>%s</span><strong>%s</strong></div>".formatted(label, value);
  }

  private static List<Long> failedPerHour(DaySummary day) {
    return IntStream.range(0, day.requestsPerHour().size())
        .mapToObj(hour -> day.routes().values().stream().mapToLong(route -> route.failedPerHour().get(hour)).sum())
        .toList();
  }

  /** Each column shows its number when someone points at it or reaches it with the keyboard. */
  private static String chart(String title, String style, List<Long> perHour) {
    long highest = Math.max(1, Collections.max(perHour));
    String columns = IntStream.range(0, perHour.size())
        .mapToObj(hour -> "<li tabindex=\"0\"><i style=\"height:%s%%\"></i><b>%s<small>%s</small></b></li>".formatted(
            String.format(Locale.ROOT, "%.1f", 100.0 * perHour.get(hour) / highest), number(perHour.get(hour)), time(hour)))
        .collect(Collectors.joining());
    return """
        <section><h2>%s</h2><p class="scale">Highest: %s</p><ol class="chart %s">%s</ol>
        <p class="hours"><span>00:00</span><span>06:00</span><span>12:00</span><span>18:00</span><span>24:00</span></p>
        </section>""".formatted(title, number(Collections.max(perHour)), style, columns);
  }

  private static String hourTable(DaySummary day) {
    List<Long> failed = failedPerHour(day);
    return table(List.of("Hour", "Requests", "Failed"), IntStream.range(0, failed.size())
        .mapToObj(hour -> List.of(time(hour), number(day.requestsPerHour().get(hour)), number(failed.get(hour)))));
  }

  private static String routeTable(DaySummary day) {
    return table(List.of("Route", "Requests", "Failed", "Half took up to", "99% took up to", "Most failures at"),
        day.routes().entrySet().stream()
            .sorted(Comparator.comparingLong((Map.Entry<String, RouteSummary> route) -> route.getValue().failed())
                .thenComparingLong(route -> route.getValue().requests()).reversed())
            .map(entry -> {
              RouteSummary route = entry.getValue();
              LatencyHistogram latency = new LatencyHistogram(route.latency());
              return List.of(name(entry.getKey()), number(route.requests()),
                  number(route.failed()) + " (" + share(route.failed(), route.requests()) + ")",
                  duration(latency.limitFor(0.5)), duration(latency.limitFor(0.99)), worstHour(route));
            }));
  }

  private static String worstHour(RouteSummary route) {
    return route.failed() == 0 ? "" : time(route.failedPerHour().indexOf(Collections.max(route.failedPerHour())));
  }

  private static String statusTable(DaySummary day, IntPredicate wanted, String nothing) {
    List<List<String>> rows = day.routes().entrySet().stream()
        .flatMap(route -> route.getValue().statuses().entrySet().stream()
            .filter(status -> wanted.test(status.getKey()))
            .map(status -> Map.entry(route.getKey(), status)))
        .sorted(Comparator.comparingLong(
            (Map.Entry<String, Map.Entry<Integer, Long>> row) -> row.getValue().getValue()).reversed())
        .map(row -> List.of(name(row.getKey()), number(row.getValue().getValue()),
            Integer.toString(row.getValue().getKey()), MEANINGS.getOrDefault(row.getValue().getKey(), "")))
        .toList();
    return rows.isEmpty() ? "<p>" + nothing + "</p>"
        : table(List.of("Route", "Requests", "Status", "Usual meaning"), rows.stream());
  }

  private static String clientTable(DaySummary day) {
    return table(List.of("Address", "Requests", "Share"), day.busiestClients().entrySet().stream()
        .limit(CLIENTS_SHOWN)
        .map(client -> List.of(client.getKey(), number(client.getValue()), share(client.getValue(), day.requests()))));
  }

  private static String table(List<String> titles, Stream<List<String>> rows) {
    return "<div class=\"wide\"><table><tr>" + cells("th", titles) + "</tr>"
        + rows.map(row -> "<tr>" + cells("td", row) + "</tr>").collect(Collectors.joining()) + "</table></div>";
  }

  /** Everything in a table goes through here, so nothing from the log can become part of the page. */
  private static String cells(String tag, List<String> texts) {
    return texts.stream().map(text -> "<" + tag + ">" + escape(text) + "</" + tag + ">").collect(Collectors.joining());
  }

  private static String name(String route) {
    return route.equals(NO_ROUTE) ? "(no route matched)" : route;
  }

  private static String number(long number) {
    return String.format(Locale.ROOT, "%,d", number);
  }

  /** Rounds towards the bad news: 99.996% must not look like 100%, nor a few failures like none. */
  private static String share(long part, long whole) {
    if (part == 0 || part == whole) {
      return part == 0 ? "0%" : "100%";
    }
    double percent = 100.0 * part / whole;
    return percent < 0.01 ? "under 0.01%" : percent > 99.99 ? "over 99.99%" : String.format(Locale.ROOT, "%.2f%%", percent);
  }

  private static String duration(int milliseconds) {
    if (milliseconds == Integer.MAX_VALUE) {
      return "over 1 min";
    }
    return milliseconds < 1_000 ? milliseconds + " ms"
        : String.format(Locale.ROOT, "%.1f s", milliseconds / 1_000.0);
  }

  private static String time(int hour) {
    return String.format(Locale.ROOT, "%02d:00", hour);
  }

  private static String escape(String text) {
    return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;").replace("'", "&#39;");
  }

  private static final String PAGE = """
      <!DOCTYPE html>
      <html lang="en">
      <head>
      <meta charset="utf-8">
      <meta name="viewport" content="width=device-width">
      <meta http-equiv="Content-Security-Policy" content="default-src 'none'; style-src 'unsafe-inline'">
      <title>Gateway report %s</title>
      <style>
      :root { color-scheme: light dark; --page: #f9f9f9; --card: #fff; --ink: #191919; --quiet: #666; --line: #e7e7e7;
        --base: #c2c2c2; --requests: #257de0; --failed: #dc3c3d; }
      @media (prefers-color-scheme: dark) { :root { --page: #0b0b0b; --card: #191919; --ink: #efefef; --quiet: #9c9c9c;
        --line: #303030; --base: #474747; --requests: #338ced; } }
      * { box-sizing: border-box; }
      body { margin: 0 auto; max-width: 960px; padding: 32px 16px; background: var(--page); color: var(--ink);
        font: 15px/1.5 system-ui, sans-serif; }
      h1 { font-size: 26px; margin: 0; } h2 { font-size: 17px; margin: 0; }
      p { margin: 4px 0; } .scale, .hours, header p { color: var(--quiet); }
      section, .tile { background: var(--card); border-radius: 8px; padding: 16px 20px; }
      section { margin-top: 16px; }
      .tiles { display: grid; grid-template-columns: repeat(auto-fit, minmax(180px, 1fr)); gap: 16px; margin-top: 24px; }
      .tile span { display: block; color: var(--quiet); } .tile strong { font-size: 26px; font-weight: 600; }
      .chart { display: flex; height: 140px; margin: 28px 0 0; padding: 0; list-style: none;
        border-bottom: 1px solid var(--base); }
      .chart li { position: relative; flex: 1; display: flex; align-items: flex-end; justify-content: center; }
      .chart i { width: calc(100%% - 2px); max-width: 24px; border-radius: 4px 4px 0 0; background: var(--requests); }
      .chart.failed i { background: var(--failed); }
      .chart b { position: absolute; bottom: 100%%; display: none; padding: 2px 8px; border-radius: 4px; z-index: 1;
        background: var(--ink); color: var(--card); white-space: nowrap; }
      .chart b small { margin-left: 6px; font-weight: 400; }
      .chart li:hover b, .chart li:focus b { display: block; } .chart li:hover i, .chart li:focus i { opacity: .75; }
      .hours { display: flex; justify-content: space-between; font-size: 13px; }
      .wide { overflow-x: auto; }
      table { width: 100%%; border-collapse: collapse; margin-top: 8px; font-variant-numeric: tabular-nums; }
      th { color: var(--quiet); font-weight: 400; } th, td { text-align: left; padding: 6px 16px 6px 0;
        border-bottom: 1px solid var(--line); overflow-wrap: anywhere; }
      summary { cursor: pointer; }
      </style>
      </head>
      <body>
      <header><h1>Gateway report</h1><p>%s, times in %s</p></header>
      <div class="tiles">%s</div>
      %s
      %s
      <section><details><summary>Numbers for each hour</summary>%s</details></section>
      <section><h2>Routes</h2><p class="scale">The routes with the most failures come first.</p>%s</section>
      <section><h2>Failed requests</h2>%s</section>
      <section><h2>Refused requests</h2>%s</section>
      <section><h2>Busiest addresses</h2><p class="scale">Many people can share one address, such as an office.</p>%s
      </section>
      </body>
      </html>
      """;
}
