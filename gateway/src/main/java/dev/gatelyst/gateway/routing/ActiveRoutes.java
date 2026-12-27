package dev.gatelyst.gateway.routing;

import dev.gatelyst.core.config.ConfigParser;
import dev.gatelyst.core.config.InvalidConfigException;
import java.util.List;
import org.springframework.cloud.gateway.event.RefreshRoutesEvent;
import org.springframework.cloud.gateway.route.Route;
import org.springframework.cloud.gateway.route.RouteLocator;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Flux;

/** The routes in use right now. They change all together or not at all. */
@Component
public class ActiveRoutes implements RouteLocator {

  private final ConfigParser parser = new ConfigParser();
  private final RouteFactory routeFactory;
  private final ApplicationEventPublisher events;
  private volatile List<Route> routes = List.of();

  ActiveRoutes(RouteFactory routeFactory, ApplicationEventPublisher events) {
    this.routeFactory = routeFactory;
    this.events = events;
  }

  /** @throws InvalidConfigException if the config is refused; the current routes then stay active */
  public void activate(String configText) {
    routes = routeFactory.create(parser.parse(configText));
    events.publishEvent(new RefreshRoutesEvent(this));
  }

  @Override
  public Flux<Route> getRoutes() {
    return Flux.fromIterable(routes);
  }
}
