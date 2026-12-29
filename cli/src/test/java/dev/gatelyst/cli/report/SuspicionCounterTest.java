package dev.gatelyst.cli.report;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class SuspicionCounterTest {

  private static final String ADDRESS = "203.0.113.9";
  private static final LocalDate DAY = LocalDate.of(2026, 12, 28);

  private final SuspicionCounter counter = new SuspicionCounter();

  @Test
  void aForgottenPasswordIsNothing() {
    logins(ADDRESS, 9, 12, 401);
    logins(ADDRESS, 9, 1, 200);

    assertThat(found()).isEmpty();
  }

  @Test
  void anOfficeWithOneAddressIsNothing() {
    logins(ADDRESS, 9, 60, 401);
    logins(ADDRESS, 9, 400, 200);

    assertThat(found()).isEmpty();
  }

  @Test
  void aJobWithAnOldPasswordIsOnlyWorthALook() {
    for (int hour = 0; hour < 24; hour++) {
      logins(ADDRESS, hour, 60, 401);
    }

    assertThat(found()).singleElement().satisfies(activity -> {
      assertThat(activity.suspicion()).isEqualTo(Suspicion.PASSWORD_GUESSING);
      assertThat(activity.veryLikely()).isFalse();
      assertThat(activity.requests()).isEqualTo(1_440);
    });
  }

  @Test
  void fastGuessingIsVeryLikelyAndShowsThatOneAttemptWorked() {
    logins(ADDRESS, 3, 500, 401);
    logins(ADDRESS, 3, 1, 302);

    assertThat(found()).singleElement().satisfies(activity -> {
      assertThat(activity.veryLikely()).isTrue();
      assertThat(activity.details()).isEqualTo("500 refused, 1 successful");
    });
  }

  @Test
  void openingTheLoginPageIsNotALogin() {
    add(ADDRESS, "GET", "/login", 9, 401, 500);
    add(ADDRESS, "POST", "/api/session", 9, 401, 500);

    assertThat(found()).isEmpty();
  }

  @Test
  void guessingFromManyAddressesIsWorthALook() {
    for (int client = 0; client < 60; client++) {
      logins("198.51.100." + client, 9, 5, 401);
    }
    logins(ADDRESS, 9, 20, 200);

    assertThat(found()).singleElement().satisfies(activity -> {
      assertThat(activity.suspicion()).isEqualTo(Suspicion.SPREAD_PASSWORD_GUESSING);
      assertThat(activity.client()).isEqualTo("60 addresses");
      assertThat(activity.details()).isEqualTo("300 refused, 20 successful");
    });
  }

  @Test
  void aBusyLoginPageWithSomeTyposIsNothing() {
    for (int client = 0; client < 200; client++) {
      logins("198.51.100." + client, 9, 2, 401);
      logins("198.51.100." + client, 9, 1, 200);
    }

    assertThat(found()).isEmpty();
  }

  @Test
  void aSearchForWeakSpotsIsVeryLikely() {
    for (String path : List.of("/.env", "/shop/.GIT/config", "/shop/%2e%2e/etc/passwd")) {
      add(ADDRESS, "GET", path, 9, 404, 1);
    }

    assertThat(found()).singleElement().satisfies(activity -> {
      assertThat(activity.suspicion()).isEqualTo(Suspicion.SCAN);
      assertThat(activity.veryLikely()).isTrue();
    });
  }

  @Test
  void oneBrokenLinkIsNothingHoweverOften() {
    add(ADDRESS, "GET", "/old-logo.png", 9, 404, 5_000);
    add(ADDRESS, "GET", "/wp-login.php", 9, 404, 50);

    assertThat(found()).isEmpty();
  }

  @Test
  void manyMissingPathsAreWorthALook() {
    for (int page = 0; page < 30; page++) {
      add(ADDRESS, "GET", "/old/" + page, 9, 404, 1);
    }

    assertThat(found()).singleElement().satisfies(activity -> assertThat(activity.veryLikely()).isFalse());
  }

  @Test
  void aPrivateFileThatWasAnsweredIsNeverMissed() {
    add(ADDRESS, "GET", "/shop/.env", 9, 200, 1);

    assertThat(found()).singleElement().satisfies(activity -> {
      assertThat(activity.suspicion()).isEqualTo(Suspicion.EXPOSED_FILE);
      assertThat(activity.details()).contains("/.env");
    });
  }

  @Test
  void anAttackCannotHideAPrivateFileThatWasAnswered() {
    add(ADDRESS, "GET", "/shop/.env", 3, 200, 1);
    for (int client = 0; client < 30_000; client++) {
      add("flood-" + client, "GET", "/x", 9, 404, 1);
    }
    for (int client = 0; client < 150; client++) {
      logins("guesser-" + client, 9, 150, 401);
    }

    assertThat(found()).hasSize(100).first().satisfies(activity -> {
      assertThat(activity.suspicion()).isEqualTo(Suspicion.EXPOSED_FILE);
      assertThat(activity.client()).isEqualTo(ADDRESS);
    });
    assertThat(counter.leftSomeOut(DAY)).isTrue();
  }

  @Test
  void aPrivateFileIsListedOnceHoweverManyAskForIt() {
    for (int client = 0; client < 5; client++) {
      add("198.51.100." + client, "GET", "/.env", 9, 200, 2);
    }

    assertThat(found()).singleElement().satisfies(activity -> {
      assertThat(activity.client()).isEqualTo("198.51.100.0 and others");
      assertThat(activity.requests()).isEqualTo(10);
    });
    assertThat(counter.leftSomeOut(DAY)).isFalse();
  }

  @ParameterizedTest
  @ValueSource(strings = {"/%2eenv", "/shop/.%65nv", "/.ENV", "/%2E%67it/config", "/%zz/.env", "/.env%"})
  void aDisguisedPrivateFileIsRecognised(String path) {
    add(ADDRESS, "GET", path, 9, 200, 1);

    assertThat(found()).extracting(SuspiciousActivity::suspicion).containsExactly(Suspicion.EXPOSED_FILE);
  }

  @ParameterizedTest
  @ValueSource(strings = {"/login/", "/login;x=1", "/api/%6Cogin", "/LOGIN//", "/login;a/;b"})
  void aDisguisedLoginIsRecognised(String path) {
    add(ADDRESS, "POST", path, 9, 401, 150);

    assertThat(found()).extracting(SuspiciousActivity::suspicion).containsExactly(Suspicion.PASSWORD_GUESSING);
  }

  @Test
  void aClientThatIgnoresTheLimitIsWorthALook() {
    add(ADDRESS, "GET", "/shop/a", 9, 429, 1_000);
    add("198.51.100.1", "GET", "/shop/a", 9, 429, 100);

    assertThat(found()).singleElement().satisfies(activity ->
        assertThat(activity.suspicion()).isEqualTo(Suspicion.OVER_LIMIT));
  }

  @Test
  void theLoudestClientIsKeptDuringAFlood() {
    logins(ADDRESS, 3, 500, 401);
    for (int client = 0; client < 100_000; client++) {
      add("flood-" + client, "GET", "/x", 9, 404, 1);
    }

    assertThat(found()).extracting(SuspiciousActivity::client).containsExactly(ADDRESS);
  }

  @Test
  void saysOverWhenThereWereTooManyAddressesToCount() {
    for (int client = 0; client < 30_000; client++) {
      logins("flood-" + client, 9, 1, 401);
    }

    assertThat(found()).singleElement().satisfies(activity -> {
      assertThat(activity.client()).startsWith("over ").endsWith(" addresses");
      assertThat(activity.details()).startsWith("over ");
    });
  }

  private void logins(String client, int hour, int times, int status) {
    add(client, "POST", "/api/login", hour, status, times);
  }

  private void add(String client, String method, String path, int hour, int status, int times) {
    for (int i = 0; i < times; i++) {
      counter.add(new AccessLogEntry(Instant.EPOCH, client, method, path, "shop", status, 1), hour);
    }
  }

  private List<SuspiciousActivity> found() {
    return counter.activities(DAY);
  }
}
