package dev.gatelyst.core.review.rules;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Compares path patterns such as {@code /orders/**} without a web framework. */
final class PathPatterns {

  private static final String EVERYTHING = "/**";

  private PathPatterns() {}

  static boolean matchesEverything(String pattern) {
    return covers(pattern, EVERYTHING);
  }

  static boolean hasSegment(String pattern, Set<String> names) {
    return segments(pattern.toLowerCase(Locale.ROOT)).stream().anyMatch(names::contains);
  }

  /** True only if every path that matches {@code narrow} surely also matches {@code wide}. */
  static boolean covers(String wide, String narrow) {
    if (wide.equals(narrow)) {
      return true;
    }
    List<String> wideSegments = segments(wide);
    List<String> narrowSegments = segments(narrow);
    for (int i = 0; i < wideSegments.size(); i++) {
      String segment = wideSegments.get(i);
      if (isRest(segment)) {
        return i == wideSegments.size() - 1;
      }
      if (i >= narrowSegments.size() || !coversSegment(segment, narrowSegments.get(i))) {
        return false;
      }
      // A * at the end also matches nothing: /a/* matches /a/, but /a/{id} and /a/*/** do not.
      if (narrowSegments.get(i).equals("*") && i == narrowSegments.size() - 1) {
        return segment.equals("*") && i == wideSegments.size() - 1;
      }
    }
    return wideSegments.size() == narrowSegments.size();
  }

  private static boolean coversSegment(String wide, String narrow) {
    if (isRest(narrow) || narrow.isEmpty()) {
      return wide.equals(narrow);
    }
    return wide.equals("*") || isVariable(wide) || wide.equals(narrow);
  }

  /** Matches the rest of the path, however long. */
  private static boolean isRest(String segment) {
    return segment.equals("**") || segment.startsWith("{*");
  }

  private static boolean isVariable(String segment) {
    return segment.matches("\\{[^*:{}]+}");
  }

  private static List<String> segments(String pattern) {
    return Arrays.asList(pattern.substring(1).split("/", -1));
  }
}
