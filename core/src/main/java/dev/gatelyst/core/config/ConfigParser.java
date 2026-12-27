package dev.gatelyst.core.config;

import java.util.List;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.dataformat.yaml.YAMLMapper;

/** Reads the routes file and refuses anything incomplete or misspelled. */
public final class ConfigParser {

  private final YAMLMapper yaml = YAMLMapper.builder()
      .enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
      .build();

  public GatewayConfig parse(String text) {
    GatewayConfig config = read(text);
    List<String> problems = config == null ? List.of("the file is empty") : config.problems();
    if (!problems.isEmpty()) {
      throw new InvalidConfigException(problems);
    }
    return config;
  }

  private GatewayConfig read(String text) {
    try {
      return yaml.readValue(text, GatewayConfig.class);
    } catch (JacksonException e) {
      throw new InvalidConfigException("cannot read the file: " + e.getOriginalMessage(), e);
    }
  }
}
