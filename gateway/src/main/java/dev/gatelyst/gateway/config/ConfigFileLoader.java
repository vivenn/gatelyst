package dev.gatelyst.gateway.config;

import dev.gatelyst.core.config.InvalidConfigException;
import dev.gatelyst.gateway.routing.ActiveRoutes;
import jakarta.annotation.PostConstruct;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Loads the routes file at startup and again whenever its content changes.
 *
 * <p>It compares content instead of using file events, because those are not reliable for Kubernetes
 * ConfigMaps and Docker volumes.
 */
@Component
public class ConfigFileLoader {

  private static final Logger LOG = LoggerFactory.getLogger(ConfigFileLoader.class);

  private final Path file;
  private final ActiveRoutes activeRoutes;
  private String lastSeen;

  public ConfigFileLoader(GatelystProperties properties, ActiveRoutes activeRoutes) {
    this.file = properties.configFile();
    this.activeRoutes = activeRoutes;
  }

  /** A bad file stops the startup: running without routes would only hide the mistake. */
  @PostConstruct
  void loadAtStartup() throws IOException {
    lastSeen = Files.readString(file);
    activeRoutes.activate(lastSeen);
    LOG.info("Loaded routes from {}", file);
  }

  @Scheduled(fixedDelayString = "${gatelyst.reload-interval:2s}", initialDelayString = "${gatelyst.reload-interval:2s}")
  void reloadIfChanged() {
    String content = readOrNull();
    if (content == null || content.equals(lastSeen)) {
      return;
    }
    lastSeen = content;
    try {
      activeRoutes.activate(content);
      LOG.info("Reloaded routes from {}", file);
    } catch (InvalidConfigException e) {
      LOG.error("New routes refused, the previous ones stay active: {}", e.getMessage());
    }
  }

  private String readOrNull() {
    try {
      return Files.readString(file);
    } catch (IOException e) {
      LOG.warn("Cannot read {}, the current routes stay active: {}", file, e.toString());
      return null;
    }
  }
}
