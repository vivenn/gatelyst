package dev.gatelyst.cli;

import java.util.List;
import java.util.Map;
import tools.jackson.databind.JsonNode;

/** The two request formats that nearly every AI service and AI gateway understands. */
enum AiProvider {

  ANTHROPIC("ANTHROPIC_API_KEY", "https://api.anthropic.com", "/v1/messages", "claude-opus-5-6") {

    @Override
    Map<String, String> headers(String key) {
      String version = "2026-10-21";
      return key == null ? Map.of("anthropic-version", version)
          : Map.of("anthropic-version", version, "x-api-key", key);
    }

    @Override
    Map<String, Object> request(String model, String instructions, String input, JsonNode schema) {
      return Map.of(
          "model", model,
          "max_tokens", MAX_TOKENS,
          "system", instructions,
          "messages", List.of(message("user", input)),
          "output_config", Map.of("format", Map.of("type", "json_schema", "schema", schema)));
    }

    @Override
    String answer(JsonNode response) {
      requireFinished(response.path("stop_reason"), "end_turn");
      return response.path("content").valueStream()
          .filter(block -> block.path("type").asString("").equals("text"))
          .reduce((first, last) -> last)
          .map(block -> block.path("text").asString(""))
          .orElse("");
    }
  },

  OPENAI("OPENAI_API_KEY", "https://api.openai.com/v1", "/chat/completions", null) {

    @Override
    Map<String, String> headers(String key) {
      return key == null ? Map.of() : Map.of("Authorization", "Bearer " + key);
    }

    @Override
    Map<String, Object> request(String model, String instructions, String input, JsonNode schema) {
      return Map.of(
          "model", model,
          "messages", List.of(message("system", instructions), message("user", input)),
          "response_format", Map.of("type", "json_schema",
              "json_schema", Map.of("name", "review", "strict", true, "schema", schema)));
    }

    @Override
    String answer(JsonNode response) {
      JsonNode choice = response.path("choices").path(0);
      requireFinished(choice.path("finish_reason"), "stop");
      return choice.path("message").path("content").asString("");
    }
  };

  /** Leaves room for the model to think. The answer itself is short. */
  private static final int MAX_TOKENS = 16_000;

  final String keyVariable;
  final String defaultUrl;
  final String path;
  /** Null when the user has to choose. */
  final String defaultModel;

  AiProvider(String keyVariable, String defaultUrl, String path, String defaultModel) {
    this.keyVariable = keyVariable;
    this.defaultUrl = defaultUrl;
    this.path = path;
    this.defaultModel = defaultModel;
  }

  /** @param key null for a service that needs none */
  abstract Map<String, String> headers(String key);

  abstract Map<String, Object> request(String model, String instructions, String input, JsonNode schema);

  /** The text the model wrote. */
  abstract String answer(JsonNode response);

  private static Map<String, Object> message(String role, String content) {
    return Map.of("role", role, "content", content);
  }

  /** An answer that was refused or cut short can still look complete. */
  private static void requireFinished(JsonNode reason, String finished) {
    if (!reason.asString("").equals(finished)) {
      throw new AiUnavailableException("the model did not finish its answer (" + reason.asString("no reason") + ")");
    }
  }
}
