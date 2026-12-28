package dev.gatelyst.cli;

import dev.gatelyst.core.review.rules.Hosts;
import java.net.URI;
import java.util.Locale;
import java.util.Optional;
import java.util.function.UnaryOperator;

/**
 * Which AI to ask, and how.
 *
 * @param key null for a service that needs none
 */
record AiSettings(AiProvider provider, URI url, String model, String key) {

  /** Empty when the user did not ask for the AI. */
  static Optional<AiSettings> from(Arguments arguments, UnaryOperator<String> environment) {
    if (arguments.ai() == null) {
      if (arguments.aiUrl() != null || arguments.aiModel() != null) {
        throw new UsageException("--ai-url and --ai-model need --ai");
      }
      return Optional.empty();
    }
    AiProvider provider = provider(arguments.ai());
    return Optional.of(new AiSettings(provider,
        url(arguments.aiUrl() == null ? provider.defaultUrl : arguments.aiUrl()),
        model(arguments.aiModel(), provider),
        key(environment.apply(provider.keyVariable), provider, arguments.aiUrl() != null)));
  }

  private static AiProvider provider(String name) {
    try {
      return AiProvider.valueOf(name.toUpperCase(Locale.ROOT));
    } catch (IllegalArgumentException e) {
      throw new UsageException("Unknown AI provider: " + ReportWriter.printable(name));
    }
  }

  private static String model(String model, AiProvider provider) {
    if (model == null && provider.defaultModel == null) {
      throw new UsageException("Choose a model with --ai-model");
    }
    return model == null ? provider.defaultModel : model;
  }

  /** The key travels with every request, so it may only cross the internet encrypted. */
  private static URI url(String text) {
    URI url;
    try {
      url = URI.create(text.replaceAll("/+$", ""));
    } catch (IllegalArgumentException e) {
      throw new UsageException("--ai-url is not a valid address");
    }
    if (url.getHost() == null || url.getUserInfo() != null || url.getQuery() != null || url.getFragment() != null) {
      throw new UsageException("--ai-url must look like https://host/path");
    }
    boolean encrypted = "https".equalsIgnoreCase(url.getScheme());
    if (!encrypted && !("http".equalsIgnoreCase(url.getScheme()) && Hosts.isPrivateNetwork(url))) {
      throw new UsageException("--ai-url must use https outside your private network");
    }
    return url;
  }

  private static String key(String value, AiProvider provider, boolean ownService) {
    String key = value == null ? "" : value.strip();
    if (key.isEmpty()) {
      if (ownService) {
        return null;
      }
      throw new UsageException("Set " + provider.keyVariable + " to your API key");
    }
    if (!key.matches("[!-~]+")) {
      throw new UsageException(provider.keyVariable + " contains characters that no API key has");
    }
    return key;
  }

  /** Keeps the key out of logs and error messages. */
  @Override
  public String toString() {
    return model + " at " + url.getHost();
  }
}
