package dev.gatelyst.cli;

/** The command line: {@code gatelyst check gatelyst.yml}. */
public final class GatelystCli {

  private GatelystCli() {}

  public static void main(String[] args) {
    System.exit(new CheckCommand(System.out, System.err, System::getenv).run(args));
  }
}
