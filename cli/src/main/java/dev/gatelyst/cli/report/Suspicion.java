package dev.gatelyst.cli.report;

/** What an attack can look like in a log, together with what else it could be. */
public enum Suspicion {

  PASSWORD_GUESSING("Password guessing",
      "a program with an old password, or many people who share one address.",
      "Put a rate limit on the login route. If a login worked after many refusals, check that account."),
  SPREAD_PASSWORD_GUESSING("Password guessing from many addresses",
      "a problem in your login service that refuses everyone.",
      "Check that people can log in. If they can, consider a second login step, because a limit for each address does"
          + " not stop this."),
  SCAN("Search for weak spots",
      "your own security test, a search engine, or an app with old links.",
      "Such searches are common, and these requests were refused. Keep your services up to date."),
  EXPOSED_FILE("A private file may be open to everyone",
      "a service that answers every path with the same page.",
      "Open the path yourself. If it shows passwords or keys, block it and replace them."),
  OVER_LIMIT("Kept going over the rate limit",
      "an app that asks too often, or a limit that is too low.",
      "Find out whose address it is before you block it.");

  private final String title;
  private final String harmless;
  private final String advice;

  Suspicion(String title, String harmless, String advice) {
    this.title = title;
    this.harmless = harmless;
    this.advice = advice;
  }

  String title() {
    return title;
  }

  String harmless() {
    return harmless;
  }

  String advice() {
    return advice;
  }
}
