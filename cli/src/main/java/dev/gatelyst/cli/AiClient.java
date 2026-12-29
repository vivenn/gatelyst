package dev.gatelyst.cli;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/** Sends one question to the user's own AI provider and reads the answer. */
final class AiClient {

  private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(10);
  private static final Duration ANSWER_TIMEOUT = Duration.ofMinutes(3);
  private static final long MAX_ANSWER_BYTES = 1_000_000;

  private final JsonMapper json = new JsonMapper();
  private final AiSettings settings;
  private final Duration answerTimeout;

  AiClient(AiSettings settings) {
    this(settings, ANSWER_TIMEOUT);
  }

  AiClient(AiSettings settings, Duration answerTimeout) {
    this.settings = settings;
    this.answerTimeout = answerTimeout;
  }

  /** @param schema the JSON schema of the answer. Fields can still be missing when a service ignores it */
  <T> T ask(String instructions, String schema, String input, Class<T> answerType) {
    String response = send(instructions, schema, input);
    try {
      T answer = json.readValue(settings.provider().answer(json.readTree(response)), answerType);
      if (answer != null) {
        return answer;
      }
    } catch (JacksonException e) {
      throw new AiUnavailableException("the answer was not in the expected format", e);
    }
    throw new AiUnavailableException("the answer was empty");
  }

  private String send(String instructions, String schema, String input) {
    AiProvider provider = settings.provider();
    HttpRequest.Builder request = HttpRequest.newBuilder(URI.create(settings.url() + provider.path))
        .header("Content-Type", "application/json")
        .POST(HttpRequest.BodyPublishers.ofString(
            json.writeValueAsString(provider.request(settings.model(), instructions, input, json.readTree(schema)))));
    provider.headers(settings.key()).forEach(request::header);

    HttpResponse<String> response = exchange(request.build());
    if (response.statusCode() != 200) {
      throw new AiUnavailableException(explain(response.statusCode()));
    }
    return response.body();
  }

  private HttpResponse<String> exchange(HttpRequest request) {
    HttpClient client = HttpClient.newBuilder().connectTimeout(CONNECT_TIMEOUT).build();
    CompletableFuture<HttpResponse<String>> response =
        client.sendAsync(request, BodyHandlers.limiting(BodyHandlers.ofString(), MAX_ANSWER_BYTES));
    try {
      return response.get(answerTimeout.toMillis(), TimeUnit.MILLISECONDS);
    } catch (TimeoutException e) {
      throw new AiUnavailableException("no answer within " + answerTimeout.toSeconds() + " seconds", e);
    } catch (ExecutionException e) {
      String reason = e.getCause() instanceof IOException ? "the connection failed" : "the request failed";
      throw new AiUnavailableException(reason + " (" + e.getCause().getClass().getSimpleName() + ")", e);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new AiUnavailableException("interrupted", e);
    } finally {
      client.shutdownNow();
    }
  }

  /** The provider's own message is left out, because some repeat part of the key. */
  private static String explain(int status) {
    return switch (status) {
      case 400 -> "the provider refused the request (400). The model may not support answers in a fixed format";
      case 401, 403 -> "the provider refused the key (" + status + ")";
      case 404 -> "the provider does not know this model or address (404)";
      case 429 -> "too many requests, or no credit left (429)";
      case 503, 529 -> "the provider is too busy right now (" + status + "). Try again later";
      default -> "the provider answered with status " + status;
    };
  }
}
