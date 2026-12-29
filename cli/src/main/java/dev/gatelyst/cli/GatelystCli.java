package dev.gatelyst.cli;

/** The command line: {@code gatelyst check gatelyst.yml} or {@code gatelyst report reports gateway.log}. */
public final class GatelystCli {

  private GatelystCli() {}

  public static void main(String[] args) {
    // The Redis library would print that nobody set up its logging.
    System.setProperty("slf4j.internal.verbosity", "ERROR");
    boolean report = args.length > 0 && args[0].equals("report");
    System.exit(report
        ? new ReportCommand(System.in, System.out, System.err, System::getenv).run(args)
        : new CheckCommand(System.out, System.err, System::getenv).run(args));
  }
}
