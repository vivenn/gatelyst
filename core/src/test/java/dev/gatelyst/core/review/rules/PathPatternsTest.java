package dev.gatelyst.core.review.rules;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.server.PathContainer;
import org.springframework.web.util.pattern.PathPattern;
import org.springframework.web.util.pattern.PathPatternParser;

/** Compares our answers with the matcher the gateway really uses. */
class PathPatternsTest {

  private static final List<String> SEGMENTS = List.of("a", "b", "ab", "", "*", "{id}", "a*", "a?", "{x:a+}", "{x:[ab]{1,2}}");
  private static final List<String> ENDINGS = List.of("", "/**", "/{*rest}");

  @Test
  void neverClaimsMoreThanTheRealMatcherAndFindsTheSimpleCases() {
    List<String> patterns = patterns();
    List<PathContainer> paths = paths();
    int covered = 0;
    for (String wide : patterns) {
      for (String narrow : patterns) {
        boolean reallyCovers = paths.stream()
            .allMatch(path -> !real(narrow).matches(path) || real(wide).matches(path));
        if (PathPatterns.covers(wide, narrow)) {
          assertThat(reallyCovers).as("%s covers %s", wide, narrow).isTrue();
          covered++;
        }
      }
    }
    assertThat(covered).isGreaterThan(patterns.size());
    assertThat(PathPatterns.covers("/a/**", "/a")).isTrue();
    assertThat(PathPatterns.covers("/a/**", "/a/{id}/b")).isTrue();
    assertThat(PathPatterns.covers("/{id}", "/a")).isTrue();
  }

  @ParameterizedTest
  @ValueSource(strings = {"/{x:admin|\\{}", "/{x:admin|\\}}", "/{x:(?x)admin #note}", "/{x:\\Qadmin\\E}",
      "/{x:ad(?:min)}", "/{x:\\x61dmin}", "/ad{x:min}", "/{x:admin|[0-9]{2}}", "/{x:admin|\\\\}"})
  void findsAdminHoweverItIsWritten(String pattern) {
    assertThat(real(pattern).matches(PathContainer.parsePath("/admin"))).isTrue();

    assertThat(PathPatterns.hasSegment(pattern, Set.of("admin"))).isTrue();
  }

  @ParameterizedTest
  @ValueSource(strings = {"/{x:admin", "/{x:(admin}", "/{x:admin|a/b}"})
  void reportsWhatItCannotRead(String pattern) {
    assertThat(PathPatterns.hasSegment(pattern, Set.of("admin"))).isTrue();
    assertThat(PathPatterns.covers(pattern, "/admin")).isFalse();
  }

  private static PathPattern real(String pattern) {
    return PathPatternParser.defaultInstance.parse(pattern);
  }

  private static List<String> patterns() {
    List<String> patterns = new ArrayList<>(List.of("/**", "/{*rest}"));
    for (String first : SEGMENTS) {
      for (String ending : ENDINGS) {
        patterns.add("/" + first + ending);
        for (String second : List.of("a", "", "*", "{key}")) {
          patterns.add("/" + first + "/" + second + ending);
        }
      }
    }
    return patterns.stream().filter(pattern -> !pattern.contains("//")).distinct().toList();
  }

  private static List<PathContainer> paths() {
    List<String> names = List.of("", "a", "b", "ab", "aa", "c");
    List<String> paths = new ArrayList<>(List.of("/"));
    for (String first : names) {
      paths.add("/" + first);
      for (String second : names) {
        paths.add("/" + first + "/" + second);
        for (String third : names) {
          paths.add("/" + first + "/" + second + "/" + third);
        }
      }
    }
    return paths.stream().distinct().map(PathContainer::parsePath).toList();
  }
}
