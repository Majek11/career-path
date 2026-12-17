package career.discovery;

import static career.discovery.JobDiscoveryProvider.*;
import static org.junit.jupiter.api.Assertions.*;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;

public class GreenhouseTest {

  public static final AtomicReference<String> payload = new AtomicReference<>();

  public static JobDiscoveryProvider fixture() {
    return new Greenhouse(req -> {
      assertEquals(
        "https://boards-api.greenhouse.io/v1/boards/demo/jobs",
        req.uri().toString()
      );
      assertTrue(req.timeout().isPresent());
      return new Greenhouse.Reply(
        200,
        new ByteArrayInputStream(payload.get().getBytes(StandardCharsets.UTF_8))
      );
    });
  }

  public static String snapshot(int id) {
    return """
    {"jobs":[{"id":%d,"title":"Developer","absolute_url":"https://example.com/job","content":"<script>bad</script>"}],"meta":{"total":1}}
    """.formatted(id);
  }

  @Test
  void rejectsDestinations() {
    for (String value : new String[] {
      "https://example.com",
      "../x",
      "%2f",
      "x?y",
      "a.b",
      "a:b",
      "#a",
      "",
    })
      assertThrows(IllegalArgumentException.class, () ->
        Greenhouse.destination(value)
      );
    assertEquals(
      Reason.DISABLED,
      assertThrows(Failure.class, () ->
        new Greenhouse().snapshot("demo")
      ).reason
    );
  }

  @Test
  void invalidReplies() {
    for (String s : new String[] {
      "",
      "{}",
      "{",
      "[]",
      snapshot(1).replace("Developer", "<b>"),
      snapshot(1).replace("https", "file"),
      snapshot(1) + "{}",
      "x".repeat(1048577),
    }) {
      var adapter = new Greenhouse(req ->
        new Greenhouse.Reply(200, new ByteArrayInputStream(s.getBytes()))
      );
      assertThrows(Failure.class, () -> adapter.snapshot("demo"));
    }
    for (int status : new int[] { 302, 429, 503 })
      assertThrows(Failure.class, () ->
        new Greenhouse(req ->
          new Greenhouse.Reply(status, InputStream.nullInputStream())
        ).snapshot("demo")
      );
  }
}
