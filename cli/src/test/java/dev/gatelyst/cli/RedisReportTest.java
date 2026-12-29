package dev.gatelyst.cli;

import static org.assertj.core.api.Assertions.assertThat;

import dev.gatelyst.cli.report.SummaryFolder;
import dev.gatelyst.core.log.RequestLog;
import io.lettuce.core.RedisClient;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.PrintStream;
import java.nio.file.Path;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.api.io.TempDir;

class RedisReportTest {

  @TempDir
  Path temp;
  private final ByteArrayOutputStream err = new ByteArrayOutputStream();

  @Test
  @EnabledIfEnvironmentVariable(named = "GATELYST_TEST_REDIS", matches = "redis.*")
  void readsEveryLineOnceAndLeavesThemInRedis() throws IOException {
    String address = System.getenv("GATELYST_TEST_REDIS");
    RedisClient client = RedisClient.create(address);
    try (var connection = client.connect()) {
      var redis = connection.sync();
      redis.del(RequestLog.REDIS_STREAM);
      for (int i = 0; i < 2_500; i++) {
        redis.xadd(RequestLog.REDIS_STREAM, RequestLog.REDIS_FIELD, """
            {"@timestamp":"2026-12-28T10:00:00Z","log":{"logger":"gatelyst.access"},"client":"198.51.100.1",\
            "method":"GET","path":"/x","route":"shop","status":200,"ms":1}""");
      }

      assertThat(report(address)).isEqualTo(0);

      assertThat(new SummaryFolder(temp).read(LocalDate.of(2026, 12, 28)).orElseThrow().requests()).isEqualTo(2_500);
      assertThat(redis.xlen(RequestLog.REDIS_STREAM)).isEqualTo(2_500);
      assertThat(err.toString()).contains("Redis holds requests since 20");
      redis.del(RequestLog.REDIS_STREAM);
    } finally {
      client.shutdown();
    }
  }

  @Test
  void saysWhatIsWrongWithoutShowingThePassword() {
    assertThat(report(null)).isEqualTo(2);
    assertThat(report("http://:hunter2@127.0.0.1")).isEqualTo(2);
    assertThat(report("redis://:hunter2@127.0.0.1:1")).isEqualTo(2);

    assertThat(err.toString()).contains("Set GATELYST_LOG_REDIS_URI", "must look like redis://", "Redis did not answer")
        .doesNotContain("hunter2");
  }

  private int report(String address) {
    return new ReportCommand(InputStream.nullInputStream(), System.out, new PrintStream(err), name -> address)
        .run("report", temp.toString(), "redis", "--zone=UTC");
  }
}
