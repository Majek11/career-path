package career.discovery;

import tools.jackson.core.*;
import tools.jackson.core.json.JsonFactory;
import tools.jackson.databind.*;
import tools.jackson.databind.json.JsonMapper;
import java.io.*;
import java.net.*;
import java.net.http.*;
import java.time.Duration;
import java.util.*;
import org.springframework.stereotype.Component;

@Component
final class Greenhouse implements JobDiscoveryProvider {

  interface Transport {
    Reply get(HttpRequest request) throws IOException;
  }

  record Reply(int status, InputStream body) {}

  private final Transport transport;
  private static final JsonMapper JSON = JsonMapper.builder(
    JsonFactory.builder()
      .streamReadConstraints(
        StreamReadConstraints.builder()
          .maxNestingDepth(32)
          .maxStringLength(65536)
          .build()
      )
      .enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
      .build()
  ).build();

  // Deliberately no networking transport or configuration switch.
  Greenhouse() {
    this(request -> {
      throw new Failure(Reason.DISABLED);
    });
  }

  Greenhouse(Transport fixture) {
    transport = fixture;
  }

  static URI destination(String token) {
    if (
      token == null || !token.matches("[a-zA-Z0-9_-]{1,80}")
    ) throw new IllegalArgumentException();
    return URI.create(
      "https://boards-api.greenhouse.io/v1/boards/" + token + "/jobs"
    );
  }

  static String text(JsonNode n, int limit) {
    if (
      !n.isTextual() ||
      n.asText().isBlank() ||
      n.asText().length() > limit ||
      n.asText().matches("(?s).*[<>].*")
    ) throw new Failure(Reason.MALFORMED);
    return n.asText().strip();
  }

  public List<JobOpportunity> snapshot(String board) {
    var request = HttpRequest.newBuilder(destination(board))
      .GET()
      .timeout(Duration.ofSeconds(8))
      .build();
    try {
      Reply reply = transport.get(request);
      try (var in = reply.body()) {
        if (reply.status() == 429) throw new Failure(Reason.RATE_LIMITED);
        if (reply.status() / 100 == 3) throw new Failure(Reason.REDIRECT);
        if (reply.status() != 200) throw new Failure(Reason.UNAVAILABLE);
        byte[] bytes = in.readNBytes(1048577);
        if (bytes.length > 1048576) throw new Failure(Reason.OVERSIZE);
        var root = JSON.readTree(bytes);
        var jobs = root.path("jobs");
        var total = root.path("meta").path("total");
        if (
          !jobs.isArray() ||
          jobs.isEmpty() ||
          jobs.size() > 500 ||
          !total.isIntegralNumber() ||
          !total.canConvertToInt() ||
          total.intValue() != jobs.size()
        ) throw new Failure(Reason.INCOMPLETE);
        var result = new LinkedHashMap<String, JobOpportunity>();
        for (var row : jobs) {
          var id = row.path("id");
          if (
            !id.isIntegralNumber() ||
            !id.canConvertToLong() ||
            id.longValue() < 1
          ) throw new Failure(Reason.MALFORMED);
          var location = row.path("location").path("name");
          var job = new JobOpportunity(
            text(row.path("title"), 200),
            id.asText(),
            text(row.path("absolute_url"), 1500),
            null,
            location.isMissingNode() || location.isNull()
              ? null
              : text(location, 200),
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            JobOpportunity.Availability.OPEN
          );
          if (result.put(id.asText(), job) != null) throw new Failure(
            Reason.INCOMPLETE
          );
        }
        return List.copyOf(result.values());
      }
    } catch (HttpTimeoutException e) {
      throw new Failure(Reason.TIMEOUT);
    } catch (JacksonException | IllegalArgumentException e) {
      throw new Failure(Reason.MALFORMED);
    } catch (IOException e) {
      throw new Failure(Reason.UNAVAILABLE);
    }
  }
}
