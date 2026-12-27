package dev.gatelyst.core.review.rules;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/** Compares path patterns such as {@code /orders/**} without a web framework. */
final class PathPatterns {

  /** A word that nobody would write a pattern for. */
  private static final String UNLIKELY_WORD = "zqxjkv";

  private PathPatterns() {}

  static boolean matchesEverything(String pattern) {
    List<String> segments = segments(pattern);
    return isRest(segments.getLast()) && segments.stream().allMatch(PathPatterns::isUnconstrained);
  }

  /**
   * True if a segment is, or was written to match, one of the names. A segment that matches any word, such as
   * {@code {id}}, does not count: reporting all of those would hide the real problems. A segment we cannot read
   * does count, so that nobody can hide a path by writing it strangely.
   */
  static boolean hasSegment(String pattern, Set<String> names) {
    return segments(pattern).stream()
        .filter(segment -> !isUnconstrained(segment))
        .map(segment -> matcher(segment, Pattern.CASE_INSENSITIVE))
        .anyMatch(matcher -> matcher.isEmpty() || names.stream().anyMatch(matcher.get()));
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
    return wide.equals("*") || isVariable(wide) || wide.equals(narrow)
        || isLiteral(narrow) && matches(wide, narrow);
  }

  /** Matches the rest of the path, however long. */
  private static boolean isRest(String segment) {
    return segment.equals("**") || segment.startsWith("{*");
  }

  private static boolean isVariable(String segment) {
    return segment.matches("\\{[^*:{}]+}");
  }

  private static boolean isUnconstrained(String segment) {
    return isRest(segment) || matches(segment, UNLIKELY_WORD);
  }

  private static boolean isLiteral(String segment) {
    return segment.chars().noneMatch(c -> c == '*' || c == '?' || c == '{');
  }

  private static boolean matches(String segment, String word) {
    return matcher(segment, 0).filter(matcher -> matcher.test(word)).isPresent();
  }

  /** Empty when the segment cannot be read. */
  private static Optional<Predicate<String>> matcher(String segment, int flags) {
    try {
      return Optional.of(Pattern.compile(toRegex(segment), flags).asMatchPredicate());
    } catch (PatternSyntaxException e) {
      return Optional.empty();
    }
  }

  private static String toRegex(String segment) {
    if (segment.startsWith("{") && endOfVariable(segment, 0) == segment.length() - 1) {
      return variableRegex(segment, 0, segment.length() - 1);
    }
    StringBuilder regex = new StringBuilder();
    for (int i = 0; i < segment.length(); i++) {
      char c = segment.charAt(i);
      if (c == '{') {
        int end = endOfVariable(segment, i);
        regex.append('(').append(variableRegex(segment, i, end)).append(')');
        i = end;
      } else {
        regex.append(switch (c) {
          case '?' -> ".";
          case '*' -> ".*";
          default -> Pattern.quote(String.valueOf(c));
        });
      }
    }
    return regex.toString();
  }

  /** The braces hold a name, optionally followed by a colon and a regular expression. */
  private static String variableRegex(String segment, int start, int end) {
    int colon = segment.indexOf(':', start);
    return colon < 0 || colon > end ? ".+" : segment.substring(colon + 1, end);
  }

  /** The regular expression can contain braces too, as in {@code {year:[0-9]{4}}}. */
  private static int endOfVariable(String segment, int start) {
    int depth = 0;
    for (int i = start; i < segment.length(); i++) {
      switch (segment.charAt(i)) {
        case '\\' -> i++;
        case '{' -> depth++;
        case '}' -> depth--;
        default -> { }
      }
      if (depth == 0) {
        return i;
      }
    }
    throw new PatternSyntaxException("Missing }", segment, start);
  }

  private static List<String> segments(String pattern) {
    return Arrays.asList(pattern.substring(1).split("/", -1));
  }
}
