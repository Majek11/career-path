package career;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.*;
import org.springframework.test.web.servlet.*;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.containers.PostgreSQLContainer;

@SpringBootTest
@AutoConfigureMockMvc
class WorkspaceTest {

  @org.springframework.boot.test.context.TestConfiguration
  static class Fixtures {

    @org.springframework.context.annotation.Bean
    @org.springframework.context.annotation.Primary
    career.discovery.JobDiscoveryProvider fixture() {
      return career.discovery.GreenhouseTest.fixture();
    }
  }

  @DynamicPropertySource
  static void database(DynamicPropertyRegistry r) {
    if (System.getenv("TEST_DB_URL") != null) {
      r.add("spring.datasource.url", () -> System.getenv("TEST_DB_URL"));
    } else {
      var pg = new PostgreSQLContainer<>("postgres:17.12");
      pg.start();
      r.add("spring.datasource.url", pg::getJdbcUrl);
      r.add("spring.datasource.username", pg::getUsername);
      r.add("spring.datasource.password", pg::getPassword);
    }
  }

  @Autowired
  MockMvc mvc;

  @Autowired
  JdbcTemplate db;

  @Autowired
  ObjectMapper json;

  static final String PASS = "synthetic-only-test";
  static final String CO = "/api/companies";
  static final String COMPANY = """
  {"name":"Demo","website":"https://www.EXAMPLE.com/jobs","status":"DISCOVERED"}
  """;
  static final String CONTACT = """
  {"name":"Example","source":"manual","email":"demo@example.com","verification":"UNVERIFIED","preference":"UNKNOWN","blocked":true}
  """;

  String email() {
    return UUID.randomUUID() + "@example.com";
  }

  String invite(String email, int hours) throws Exception {
    String token = UUID.randomUUID().toString().replace("-", "").repeat(2);
    db.update(
      "insert into invitations(digest,email,expires) values(encode(sha256(?::bytea),'hex'),?,now()+? * interval '1 hour')",
      token,
      email,
      hours
    );
    return json.writeValueAsString(
      Map.of("email", email, "password", PASS, "token", token)
    );
  }

  class Browser {

    MockHttpSession session = new MockHttpSession();

    String call(
      MockHttpServletRequestBuilder req,
      int expected
    ) throws Exception {
      var result = mvc
        .perform(
          req.session(session).with(r -> {
            r.setRemoteAddr("test-" + session.getId());
            return r;
          })
        )
        .andReturn()
        .getResponse();
      assertEquals(expected, result.getStatus());
      return result.getContentAsString();
    }

    String send(
      MockHttpServletRequestBuilder req,
      String body,
      int expected
    ) throws Exception {
      String csrf = json
        .readTree(call(get("/api/csrf"), 200))
        .get("token")
        .asText();
      if (body != null) req.contentType("application/json").content(body);
      return call(req.header("X-CSRF-TOKEN", csrf), expected);
    }

    void login(String email, String pass, int code) throws Exception {
      send(
        post("/api/login").param("username", email).param("password", pass),
        null,
        code
      );
    }

    String register() throws Exception {
      String email = email();
      send(post("/api/accept"), invite(email, 1), 200);
      login(email, PASS, 204);
      return email;
    }
  }

  @Test
  void identity() throws Exception {
    Browser a = new Browser();
    a.call(get(CO), 401);
    a.call(post("/api/accept"), 403);
    String email = email(),
      body = invite(email, 1);
    a.send(post("/api/accept"), invite(email, -1), 400);
    a.send(post("/api/accept"), body, 200);
    a.send(post("/api/accept"), body, 400);
    a.login(email, "incorrect", 401);
    String id = a.session.getId();
    a.login(email, PASS, 204);
    assertNotEquals(id, a.session.getId());
    a.call(get("/api/me"), 200);
    db.update("update accounts set active=false where email=?", email);
    a.call(get(CO), 401);
    a.send(post("/api/logout"), null, 204);
    assertTrue(a.session.isInvalid());
    new Browser().login(email, PASS, 401);
  }

  @Test
  void simultaneousAcceptance() throws Exception {
    String body = invite(email(), 1);
    try (var pool = Executors.newFixedThreadPool(2)) {
      Callable<Integer> job = () -> {
        Browser b = new Browser();
        String token = json
          .readTree(b.call(get("/api/csrf"), 200))
          .get("token")
          .asText();
        return mvc
          .perform(
            post("/api/accept")
              .session(b.session)
              .header("X-CSRF-TOKEN", token)
              .contentType("application/json")
              .content(body)
          )
          .andReturn()
          .getResponse()
          .getStatus();
      };
      var results = pool.invokeAll(List.of(job, job));
      assertEquals(
        Set.of(200, 400),
        Set.of(results.get(0).get(), results.get(1).get())
      );
    }
  }

  @Test
  void profileAndSearch() throws Exception {
    Browser a = new Browser();
    a.register();
    String bio = """
    {"firstName":"Demo","lastName":"User","years":3,"experience":[{"company":"Test","position":"Engineer","started":"2020-01-01","ongoing":true}]}
    """;
    a.send(put("/api/profile"), bio, 200);
    a.send(
      put("/api/profile").header("X-Version", 1),
      bio.replace("Demo", "Updated"),
      200
    );
    a.send(
      put("/api/profile").header("X-Version", 2),
      bio.replace("true", "false"),
      400
    );
    assertTrue(a.call(get("/api/profile"), 200).contains("Updated"));
    String prefs = """
    {"titles":"Engineer","mode":"REMOTE","salary":50000,"currency":"USD"}
    """;
    a.send(put("/api/preferences"), prefs.replace("USD", "BAD"), 400);
    a.send(put("/api/preferences"), prefs, 200);
    assertTrue(a.call(get("/api/preferences"), 200).contains("REMOTE"));
  }

  @Test
  void isolation() throws Exception {
    Browser a = new Browser(),
      b = new Browser();
    a.register();
    b.register();
    String path = CO + "/" + a.send(post(CO), COMPANY, 200).replace("\"", "");
    String contacts = path + "/contacts";
    String person =
      contacts + "/" + a.send(post(contacts), CONTACT, 200).replace("\"", "");
    a.send(
      put(person).header("X-Version", 1),
      CONTACT.replace("Example", "Changed"),
      200
    );
    assertTrue(a.call(get(contacts), 200).contains("Changed"));
    b.call(get(path), 404);
    b.call(get(contacts), 404);
    b.send(put(path), COMPANY, 404);
    b.send(post(contacts), CONTACT, 404);
    b.send(put(person), CONTACT, 404);
    b.send(delete(person), null, 404);
    a.send(
      put(path).header("X-Version", 1),
      COMPANY.replace("DISCOVERED", "ARCHIVED"),
      200
    );
    assertTrue(a.call(get(path), 200).contains("ARCHIVED"));
    a.send(
      post(CO),
      COMPANY.replace("www.EXAMPLE.com/jobs", "example.com"),
      409
    );
    a.send(put(path).header("X-Version", 2), COMPANY, 200);
    b.send(post(CO), COMPANY, 200);
    a.send(delete(person).header("X-Version", 2), null, 200);
    assertEquals("[]", a.call(get(contacts), 200));
  }

  @Test
  void databaseConstraint() {
    assertThrows(DataIntegrityViolationException.class, () ->
      db.update(
        "insert into profiles(owner,body) values(gen_random_uuid(),'{}')"
      )
    );
  }

  @Test
  void profileOwnership() throws Exception {
    Browser first = new Browser(),
      second = new Browser();
    first.register();
    second.register();
    first.send(
      put("/api/profile"),
      """
      {"firstName":"Private","lastName":"Example","years":0,"experience":[]}
      """,
      200
    );
    assertFalse(second.call(get("/api/profile"), 200).contains("Private"));
    first.send(
      put("/api/preferences"),
      """
      {"titles":"Private","mode":"REMOTE"}
      """,
      200
    );
    assertEquals("{}", second.call(get("/api/preferences"), 200));
  }

  @Test
  void staleAndRevoked() throws Exception {
    Browser a = new Browser();
    String address = email(),
      body = invite(address, 1);
    db.update("update invitations set revoked=now() where email=?", address);
    a.send(post("/api/accept"), body, 400);
    String registered = a.register();
    a.send(post(CO), COMPANY.replace("https://", "//"), 400);
    a.send(post(CO), "x".repeat(262145), 413);
    String path =
      CO + "/" + json.readTree(a.send(post(CO), COMPANY, 200)).asText();
    a.send(put(path).header("X-Version", 1), COMPANY, 200);
    a.send(put(path).header("X-Version", 1), COMPANY, 412);
    a.call(get(CO + "?size=51"), 400);
    db.update("delete from accounts where email=?", registered);
    new Browser().send(post("/api/accept"), invite(registered, 1), 200);
    a.call(get(CO), 401);
  }

  @Test
  void linksAndOwnership() throws Exception {
    Browser a = new Browser(),
      b = new Browser();
    a.register();
    b.register();
    a.send(
      put("/api/profile"),
      """
      {"firstName":"A","lastName":"B","years":2,"portfolio":"https://user@example.com","experience":[]}
      """,
      400
    );
    String company = json.readTree(a.send(post(CO), COMPANY, 200)).asText();
    String foreign = json.readTree(b.send(post(CO), COMPANY, 200)).asText();
    String contact = json
      .readTree(b.send(post(CO + "/" + foreign + "/contacts"), CONTACT, 200))
      .asText();
    a.send(
      post(CO + "/" + company + "/contacts"),
      CONTACT.replace("UNVERIFIED", "VERIFIED"),
      400
    );
    String data = "{\"title\":\"Dev\",\"availability\":\"OPEN\"}";
    String path =
      "/api/jobs/" +
      json
        .readTree(a.send(post("/api/jobs?company=" + company), data, 200))
        .asText();
    a.send(
      put(path + "/application").header("X-Version", 0),
      "{\"stage\":\"SAVED\",\"contacts\":[\"" + contact + "\"]}",
      404
    );
    assertTrue(
      json
        .readTree(a.call(get(path), 200))
        .get("application")
        .isNull()
    );
    b.send(
      put(path + "/archive?archived=true").header("X-Version", 1),
      null,
      404
    );
    a.send(put(path).header("X-Version", 1), data, 200);
    a.send(put(path).header("X-Version", 1), data, 412);
  }

  @Test
  void tracking() throws Exception {
    Browser a = new Browser(),
      b = new Browser();
    a.call(get("/api/jobs"), 401);
    a.register();
    b.register();
    String company = json.readTree(a.send(post(CO), COMPANY, 200)).asText();
    String url = "/api/jobs?company=" + company;
    String data = """
    {"title":"Developer","externalId":"A","workplace":"REMOTE","availability":"UNKNOWN"}
    """;
    b.send(post(url), data, 404);
    String id = json.readTree(a.send(post(url), data, 200)).asText();
    a.send(post(url), data, 409);
    String path = "/api/jobs/" + id;
    b.call(get(path), 404);
    b.send(put(path).header("X-Version", 1), data, 404);
    a.call(get("/api/jobs?size=51"), 400);
    a.send(
      put("/api/preferences"),
      """
      {"titles":"Developer","mode":"ONSITE","locations":"City"}
      """,
      200
    );
    var match = json.readTree(a.call(get(path), 200)).get("match");
    assertEquals(30, match.get("score").asInt());
    assertEquals(40, match.get("known").asInt());
    assertEquals(
      0,
      json.readTree(a.call(get("/api/jobs?size=1&page=1"), 200)).size()
    );
    String app = path + "/application";
    String saved = "{\"stage\":\"SAVED\",\"contacts\":[]}";
    b.send(put(app).header("X-Version", 0), saved, 404);
    a.send(put(app).header("X-Version", 0), saved, 200);
    a.send(
      put(app).header("X-Version", 1),
      saved.replace("SAVED", "APPLIED"),
      200
    );
    a.send(put(app).header("X-Version", 2), saved, 200);
    a.send(put(app).header("X-Version", 2), saved, 412);
    a.send(
      put(path + "/archive?archived=true").header("X-Version", 1),
      null,
      200
    );
    assertEquals(
      3,
      json
        .readTree(a.call(get(path), 200))
        .get("history")
        .size()
    );
    assertThrows(org.springframework.dao.DataAccessException.class, () ->
      db.update("delete from transitions where job=?::uuid", id)
    );
  }

  @Test
  void synchronization() throws Exception {
    Browser a = new Browser(),
      b = new Browser();
    a.register();
    b.register();
    String company = json.readTree(a.send(post(CO), COMPANY, 200)).asText();
    String board = CO + "/" + company + "/board";
    String config = "{\"source\":\"GREENHOUSE\",\"token\":\"demo\"}";
    b.send(put(board), config, 404);
    b.call(get(board), 404);
    a.send(put(board), config, 200);
    var fixture = career.discovery.GreenhouseTest.payload;
    String first = career.discovery.GreenhouseTest.snapshot(1);
    fixture.set(first);
    try (var pool = Executors.newFixedThreadPool(2)) {
      String token = json
        .readTree(a.call(get("/api/csrf"), 200))
        .get("token")
        .asText();
      Callable<Integer> work = () ->
        mvc
          .perform(
            post(board + "/refresh")
              .session(a.session)
              .header("X-CSRF-TOKEN", token)
          )
          .andReturn()
          .getResponse()
          .getStatus();
      var results = pool.invokeAll(List.of(work, work));
      assertEquals(
        Set.of(200, 429),
        Set.of(results.get(0).get(), results.get(1).get())
      );
    }
    String path =
      "/api/jobs/" +
      json
        .readTree(a.call(get("/api/jobs"), 200))
        .get(0)
        .get("id")
        .asText();
    assertFalse(a.call(get(path), 200).contains("<script>"));
    a.send(
      put(path + "/application").header("X-Version", 0),
      "{\"stage\":\"SAVED\",\"contacts\":[]}",
      200
    );
    for (String payload : List.of(
      first,
      "{",
      first.replace("\"total\":1", "\"total\":2"),
      career.discovery.GreenhouseTest.snapshot(2)
    )) {
      db.update(
        "update boards set attempted=null where company=?::uuid",
        company
      );
      fixture.set(payload);
      a.send(post(board + "/refresh"), null, 200);
      var detail = json.readTree(a.call(get(path), 200));
      boolean changed = payload.contains("\"id\":2");
      assertEquals(
        changed ? "CLOSED" : "OPEN",
        detail.get("availability").asText()
      );
      assertEquals(1, detail.get("history").size());
      assertEquals(
        changed ? 2 : 1,
        json.readTree(a.call(get("/api/jobs"), 200)).size()
      );
    }
  }
}
