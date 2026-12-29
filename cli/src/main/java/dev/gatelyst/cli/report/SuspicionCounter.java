package dev.gatelyst.cli.report;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * Looks for signs of an attack in one day of traffic.
 *
 * <p>The limits are chosen so that a person who forgot a password stays far below them. They are a judgement, not
 * measured on real attacks.
 */
final class SuspicionCounter {

  private static final int HOURS = 24;
  /** During an attack from many addresses, only those with the most refused requests are kept. */
  private static final int CLIENTS_IN_MEMORY = 10_000;
  private static final int IN_SUMMARY = 100;

  private static final int REFUSED_LOGINS = 20;
  /** A job that retries every minute reaches 60, a person far less. */
  private static final int REFUSED_LOGINS_IN_AN_HOUR = 100;
  private static final int REFUSED_LOGINS_FROM_MANY = 200;
  private static final int MANY_CLIENTS = 50;
  /** Nobody asks for three of these by accident. */
  private static final int DIFFERENT_PROBES = 3;
  private static final int DIFFERENT_MISSING_PATHS = 30;
  private static final int OVER_LIMIT = 1_000;

  private static final Set<Integer> LOGIN_REFUSED = Set.of(400, 401, 403, 422, 429);

  private final Map<String, Client> clients = new HashMap<>();
  /** Kept apart from the clients, so that an attack from many addresses cannot push them out. */
  private final Map<String, ShownSecret> shownSecrets = new TreeMap<>();
  private long successfulLogins;
  private boolean forgotSome;

  void add(AccessLogEntry entry, int hour) {
    boolean login = entry.method().equals("POST") && KnownPaths.isLogin(entry.path());
    boolean refused = entry.status() >= 400 && entry.status() < 500;
    boolean succeeded = entry.status() < 400;
    if (entry.status() / 100 == 2) {
      KnownPaths.secret(entry.path()).ifPresent(secret ->
          shownSecrets.computeIfAbsent(secret, name -> new ShownSecret(entry.client())).add(entry.client()));
    }
    if (!login && !refused) {
      return;
    }
    Client client = clients.computeIfAbsent(entry.client(), address -> new Client());
    if (refused) {
      client.addRefused(entry);
    }
    if (login && succeeded) {
      client.successfulLogins++;
      successfulLogins++;
    }
    if (login && LOGIN_REFUSED.contains(entry.status())) {
      client.refusedLoginsPerHour[hour]++;
    }
    forgetTheQuietest();
  }

  private void forgetTheQuietest() {
    if (clients.size() >= 2 * CLIENTS_IN_MEMORY) {
      List<String> quietest = clients.entrySet().stream()
          .sorted(Comparator.comparingLong(client -> client.getValue().refused))
          .limit(CLIENTS_IN_MEMORY)
          .map(Map.Entry::getKey)
          .toList();
      quietest.forEach(clients::remove);
      forgotSome = true;
    }
  }

  /** The most important ones first. */
  List<SuspiciousActivity> activities(LocalDate day) {
    return allActivities(day).stream().sorted(SuspiciousActivity.MOST_IMPORTANT_FIRST).limit(IN_SUMMARY).toList();
  }

  /** True when there was more than the summary can hold. */
  boolean leftSomeOut(LocalDate day) {
    return forgotSome || allActivities(day).size() > IN_SUMMARY;
  }

  private List<SuspiciousActivity> allActivities(LocalDate day) {
    List<SuspiciousActivity> found = new ArrayList<>();
    shownSecrets.forEach((secret, shown) -> found.add(new SuspiciousActivity(day, Suspicion.EXPOSED_FILE, false,
        shown.firstClient + (shown.toOthers ? " and others" : ""), shown.requests, "Received an answer for " + secret)));
    clients.forEach((address, client) -> client.describe(day, address, found));
    describeSpreadGuessing(day, found);
    return found;
  }

  /** Counts only addresses that did not stand out on their own. */
  private void describeSpreadGuessing(LocalDate day, List<SuspiciousActivity> found) {
    List<Client> guessing = clients.values().stream()
        .filter(client -> client.refusedLogins() > 0 && !client.isGuessingPasswords()).toList();
    String atLeast = forgotSome ? "over " : "";
    long refused = guessing.stream().mapToLong(Client::refusedLogins).sum();
    if (guessing.size() >= MANY_CLIENTS && refused >= REFUSED_LOGINS_FROM_MANY && refused > 3 * successfulLogins) {
      found.add(new SuspiciousActivity(day, Suspicion.SPREAD_PASSWORD_GUESSING, false,
          atLeast + Html.number(guessing.size()) + " addresses", refused, atLeast + logins(refused, successfulLogins)));
    }
  }

  private static String logins(long refused, long successful) {
    return Html.number(refused) + " refused, " + Html.number(successful) + " successful";
  }

  private static final class ShownSecret {

    private final String firstClient;
    private boolean toOthers;
    private long requests;

    ShownSecret(String firstClient) {
      this.firstClient = firstClient;
    }

    void add(String client) {
      requests++;
      toOthers |= !client.equals(firstClient);
    }
  }

  private static final class Client {

    private final long[] refusedLoginsPerHour = new long[HOURS];
    private final Set<String> probes = new TreeSet<>();
    /** Hashes, because the paths themselves could be long. */
    private final Set<Integer> missingPaths = new HashSet<>();
    private long successfulLogins;
    private long refused;
    private long overLimit;

    void addRefused(AccessLogEntry entry) {
      refused++;
      KnownPaths.probe(entry.path()).ifPresent(probes::add);
      if (entry.status() == 404 && missingPaths.size() < DIFFERENT_MISSING_PATHS) {
        missingPaths.add(entry.path().hashCode());
      }
      if (entry.status() == 429) {
        overLimit++;
      }
    }

    long refusedLogins() {
      return Arrays.stream(refusedLoginsPerHour).sum();
    }

    /** In an office with one address, most logins work. */
    boolean isGuessingPasswords() {
      return refusedLogins() >= REFUSED_LOGINS && refusedLogins() > 3 * successfulLogins;
    }

    private boolean isGuessingFast() {
      return Arrays.stream(refusedLoginsPerHour).max().orElse(0) >= REFUSED_LOGINS_IN_AN_HOUR
          && refusedLogins() > 10 * successfulLogins;
    }

    void describe(LocalDate day, String address, List<SuspiciousActivity> found) {
      if (isGuessingPasswords()) {
        found.add(new SuspiciousActivity(day, Suspicion.PASSWORD_GUESSING, isGuessingFast(), address, refusedLogins(),
            logins(refusedLogins(), successfulLogins)));
      }
      if (probes.size() >= DIFFERENT_PROBES) {
        found.add(new SuspiciousActivity(day, Suspicion.SCAN, true, address, refused,
            "Tried " + String.join(" ", probes)));
      } else if (missingPaths.size() >= DIFFERENT_MISSING_PATHS) {
        found.add(new SuspiciousActivity(day, Suspicion.SCAN, false, address, refused,
            DIFFERENT_MISSING_PATHS + " or more different paths that do not exist"));
      }
      if (overLimit >= OVER_LIMIT && !isGuessingPasswords()) {
        found.add(new SuspiciousActivity(day, Suspicion.OVER_LIMIT, false, address, overLimit,
            Html.number(overLimit) + " requests over the limit"));
      }
    }
  }
}
