package dev.gatelyst.core.config;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Everything a user can write in the routes file. */
public record GatewayConfig(List<Route> routes) {

  public GatewayConfig {
    routes = routes == null ? List.of() : List.copyOf(routes);
  }

  /** Lists every problem at once, so users do not have to fix them one by one. */
  List<String> problems() {
    if (routes.isEmpty()) {
      return List.of("no routes defined");
    }
    List<String> problems = new ArrayList<>();
    Set<String> ids = new HashSet<>();
    for (int i = 0; i < routes.size(); i++) {
      Route route = routes.get(i);
      String name = route.id() == null ? "route #" + (i + 1) : route.id();
      route.problems().forEach(problem -> problems.add(name + ": " + problem));
      if (route.id() != null && !ids.add(route.id())) {
        problems.add(name + ": id is used more than once");
      }
    }
    return problems;
  }
}
