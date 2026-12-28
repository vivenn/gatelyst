package dev.gatelyst.cli;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class CheckCommandTest {

  private static final String MEDIUM =
      "routes: [{id: open, path: /open, upstream: 'https://a.example.com', auth: PUBLIC, timeout: PT1S}]";

  @TempDir
  Path folder;
  private final ByteArrayOutputStream out = new ByteArrayOutputStream();
  private final ByteArrayOutputStream err = new ByteArrayOutputStream();

  @Test
  void passesASafeFile() {
    assertThat(run("check", "../gatelyst.example.yml")).isEqualTo(0);
    assertThat(out.toString()).contains("nothing unsafe found");
  }

  @Test
  void failsOnUnsafeRoutesAndSaysHowToFixThem() throws IOException {
    String file = file(MEDIUM.replace("/open", "/admin"));

    assertThat(run("check", file)).isEqualTo(1);
    assertThat(out.toString()).contains("HIGH   GL001  route \"open\"", "Fix: auth: JWT", "1 high, 1 medium, 0 low");
  }

  @Test
  void theUserChoosesWhatFails() throws IOException {
    String file = file(MEDIUM);

    assertThat(run("check", file)).isEqualTo(0);
    assertThat(run("check", "--fail-on=medium", file)).isEqualTo(1);
    assertThat(run("check", file, "--fail-on=low")).isEqualTo(1);
    assertThat(run("check", file, "--fail-on=never")).isEqualTo(0);
  }

  @Test
  void aFileThatCannotBeCheckedNeverPasses() throws IOException {
    assertThat(run("check", folder.resolve("missing.yml").toString())).isEqualTo(2);
    assertThat(run("check", folder.toString())).isEqualTo(2);
    assertThat(run("check", file("routes: [{id: x}]"))).isEqualTo(2);
    assertThat(run("check", file(""))).isEqualTo(2);
    assertThat(run("check", file(MEDIUM), "--fail-on=hgh")).isEqualTo(2);
    assertThat(run("check", file(MEDIUM), "--unknown")).isEqualTo(2);
    assertThat(run("check")).isEqualTo(2);
    assertThat(run()).isEqualTo(2);
    assertThat(err.toString()).contains("There is no file", "Usage: gatelyst check", "path must start with /");
  }

  @Test
  void aStrangersFileCannotFakeOutput() throws IOException {
    String file = file(MEDIUM.replace("id: open", "id: \"x\\n::set-env name=A::b\\e[2K\\u202E\""));

    run("check", file);

    assertThat(out.toString().lines()).noneMatch(line -> line.strip().startsWith("::"));
    assertThat(out.toString()).doesNotContain("\u001b", "\u202e");
  }

  private int run(String... args) {
    return new CheckCommand(new PrintStream(out), new PrintStream(err), name -> null).run(args);
  }

  private String file(String text) throws IOException {
    return Files.writeString(folder.resolve("routes.yml"), text).toString();
  }
}
