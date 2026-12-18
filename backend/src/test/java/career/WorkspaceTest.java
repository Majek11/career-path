package career;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;

import tools.jackson.databind.ObjectMapper;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.*;
import org.springframework.test.web.servlet.*;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.containers.PostgreSQLContainer;
import org.springframework.core.env.Environment;
import org.springframework.beans.factory.annotation.Autowired;

@SpringBootTest(
  properties = {
    "spring.flyway.enabled=true",
    "spring.datasource.username=career",
    "ACCOUNT_RETIRE_KEY=aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa",
    "ACCOUNT_RETIRE_KEY_VERSION=1",
  }
)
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
      var pg = new PostgreSQLContainer<>("postgres:17.12")
        .withInitScript("test-roles.sql");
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
  Environment environment;

  @Autowired
  ObjectMapper json;

  @BeforeEach
  void syntheticSecurityKeys() {
    db.execute("do $$ begin if not exists(select from pg_roles where rolname='career_runtime') then create role career_runtime nologin nosuperuser nocreatedb nocreaterole; end if; end $$");
    byte[] suppressionKey=HexFormat.of().parseHex("bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb");
    byte[] actionKey=HexFormat.of().parseHex("aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa");
    db.update("insert into suppression_keyring(version,secret) values(1,?) on conflict do nothing",suppressionKey);
    db.update("insert into account_action_keyring(version,secret) values(1,?) on conflict do nothing",actionKey);
    db.execute("grant usage on schema public to career_runtime");
    db.execute("grant execute on function retire_account(uuid,boolean,smallint,bigint,uuid,bytea) to career_runtime");
    db.execute("select rekey_suppression()");
  }

  @Test
  void runtimeCannotReadSigningKeysOrForgeAccountRetirement() {
    var denied=assertThrows(org.springframework.dao.DataAccessException.class,()->db.execute((org.springframework.jdbc.core.ConnectionCallback<Void>) connection -> {
      try (var statement=connection.createStatement()) {
        statement.execute("set role career_runtime");
        try (var check=statement.executeQuery("select has_table_privilege(current_user,'suppression_keyring','select') or has_table_privilege(current_user,'account_action_keyring','select')")) {
          check.next();
          assertFalse(check.getBoolean(1));
        }
        try {
          statement.execute("delete from accounts where false");
          fail("Runtime role must not be able to delete accounts directly");
        } catch(java.sql.SQLException deniedDelete) {
          assertEquals("42501",deniedDelete.getSQLState());
        }
        try (var call=connection.prepareStatement("select retire_account(?,false,1,?,?,?)")) {
          call.setObject(1,UUID.randomUUID());
          call.setLong(2,java.time.Instant.now().getEpochSecond()+30);
          call.setObject(3,UUID.randomUUID());
          call.setBytes(4,new byte[32]);
          call.execute();
        } finally {
          statement.execute("reset role");
        }
      }
      return null;
    }));
    assertNotNull(denied);
  }

  @Test
  void publicCannotExecuteSecurityDefinerRoutines() {
    Integer exposed=db.queryForObject("select count(*) from pg_proc p join pg_namespace n on n.oid=p.pronamespace where n.nspname='public' and p.prosecdef and has_function_privilege('public',p.oid,'execute')",Integer.class);
    assertEquals(0,exposed);
  }

  @Test
  void incorrectRuntimeCredentialCannotAuthenticate() {
    String url=environment.getProperty("spring.datasource.url");
    assertNotNull(url);
    assertThrows(java.sql.SQLException.class,()->java.sql.DriverManager.getConnection(url,"career_runtime","intentionally-invalid-test-password"));
  }

  @Test
  void readinessExposesOnlyHealthStatus() throws Exception {
    mvc.perform(get("/actuator/health/readiness"))
      .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isOk())
      .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.status").value("UP"));
  }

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
      var mvcResult = mvc
        .perform(
          req.session(session).with(r -> {
            r.setRemoteAddr("test-" + session.getId());
            return r;
          })
        )
        .andReturn();
      var result=mvcResult.getResponse();
      assertEquals(expected, result.getStatus(), () -> String.valueOf(mvcResult.getResolvedException()));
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

  static final String PERSON = """
  {"name":"Test Lead","source":"manual","email":"Lead@example.com","role":"ENGINEERING_MANAGER","preference":"EMAIL","verification":"UNVERIFIED","blocked":false,"linkedin":"https://www.linkedin.com/in/example-fixture/","observed":"2025-01-01"}
  """;

  class ThreadFixture {

    Browser a = new Browser();
    String email, company, contacts, person, start, path;

    ThreadFixture() throws Exception {
      email = a.register();
      company = json.readTree(a.send(post(CO), COMPANY, 200)).asText();
      contacts = CO + "/" + company + "/contacts";
      person = json.readTree(a.send(post(contacts), PERSON, 200)).asText();
      start = json.writeValueAsString(
        Map.of(
          "company",
          company,
          "contact",
          person,
          "template",
          "MANAGER",
          "channel",
          "EMAIL"
        )
      );
      path =
        "/api/outreach/" +
        json.readTree(a.send(post("/api/outreach"), start, 200)).asText();
    }

    tools.jackson.databind.JsonNode read() throws Exception {
      return json.readTree(a.call(get(path), 200));
    }

    void act(String action, int expected) throws Exception {
      a.send(
        post(path).header("X-Version", read().get("version").asLong()),
        "{\"action\":\"" + action + "\"}",
        expected
      );
    }
  }

  @Test
  void outreachOwnership() throws Exception {
    var f = new ThreadFixture();
    var g = new ThreadFixture();
    g.a.call(get(f.path), 404);
    g.a.send(
      post(f.path).header("X-Version", 1),
      "{\"action\":\"APPROVE\"}",
      404
    );
    g.a.send(post("/api/outreach"), f.start, 404);
    f.a.send(post("/api/outreach"), f.start, 409);
    f.a.send(post("/api/outreach"), f.start.replace("EMAIL", "LINKEDIN"), 403);
    f.a.send(
      post("/api/outreach"),
      f.start.replace("MANAGER", "OPPORTUNITY"),
      400
    );
    String other = json
      .readTree(
        f.a.send(post(CO), COMPANY.replace("EXAMPLE.com", "example.org"), 200)
      )
      .asText();
    f.a.send(post("/api/outreach"), f.start.replace(f.company, other), 404);
    String job = json
      .readTree(
        f.a.send(
          post("/api/jobs?company=" + other),
          "{\"title\":\"Test\",\"availability\":\"OPEN\"}",
          200
        )
      )
      .asText();
    var bad = (tools.jackson.databind.node.ObjectNode) json.readTree(
      f.start
    );
    f.a.send(post("/api/outreach"), bad.put("job", job).toString(), 404);
    assertEquals(1, json.readTree(g.a.call(get("/api/outreach"), 200)).size());
  }

  @Test
  void classificationAndSuppression() throws Exception {
    var f = new ThreadFixture();
    var a = f.a;
    var person = json.readTree(a.call(get(f.contacts), 200)).get(0);
    assertEquals("ENGINEERING_MANAGER", person.get("role").asText());
    assertEquals("USER", person.get("provenance").asText());
    assertEquals("UNVERIFIED", person.get("verification").asText());
    a.send(
      post(f.contacts),
      PERSON.replace("Lead@", "lead@").replace(
        "example-fixture",
        "another-fixture"
      ),
      409
    );
    a.send(
      post(f.contacts),
      PERSON.replace("Lead@", "new@")
        .replace("www.", "")
        .replace("fixture/", "FIXTURE"),
      409
    );
    a.send(post(f.contacts), PERSON.replace("UNVERIFIED", "VERIFIED"), 400);
    f.act("APPROVE", 200);
    f.act("EXPORT", 200);
    f.act("CONTACTED", 200);
    f.act("DECLINED", 200);
    assertEquals("DECLINED", f.read().get("status").asText());
    f.act("FOLLOW_UP", 400);
    a.send(
      delete(f.contacts + "/" + f.person).header("X-Version", 2),
      null,
      200
    );
    String recreated = json
      .readTree(
        a.send(
          post(f.contacts),
          PERSON.replace("Test Lead", "Changed name"),
          200
        )
      )
      .asText();
    assertTrue(
      json
        .readTree(a.call(get(f.contacts), 200))
        .get(0)
        .get("blocked")
        .asBoolean()
    );
    a.send(post("/api/outreach"), f.start.replace(f.person, recreated), 403);
  }

  @Test
  void draftLifecycle() throws Exception {
    var f = new ThreadFixture();
    var a = f.a;
    assertFalse(f.read().get("body").asText().contains("null"));
    f.act("EXPORT", 400);
    f.act("APPROVE", 200);
    a.send(
      post(f.path).header("X-Version", 2),
      "{\"action\":\"EDIT\",\"body\":\"Draft text\",\"subject\":\"Subject\"}",
      200
    );
    f.act("EXPORT", 400);
    f.act("APPROVE", 200);
    a.send(
      put(f.contacts + "/" + f.person).header("X-Version", 1),
      PERSON.replace("Lead@", "new@"),
      200
    );
    assertEquals("DRAFT", f.read().get("review").asText());
    f.act("EXPORT", 400);
    f.act("APPROVE", 200);
    f.act("EXPORT", 200);
    assertEquals("NOT_CONTACTED", f.read().get("status").asText());
    f.act("CONTACTED", 200);
    f.act("CONTACTED", 400);
    a.send(
      post(f.path).header("X-Version", 8),
      "{\"action\":\"SCHEDULE\",\"next\":\"2030-06-01\"}",
      200
    );
    assertEquals("2030-06-01", f.read().get("next_follow_up").asText());
    a.send(
      post(f.path).header("X-Version", 9),
      "{\"action\":\"FOLLOW_UP\",\"template\":\"NO_RESPONSE\"}",
      200
    );
    f.act("REPLIED", 200);
    assertTrue(f.read().get("next_follow_up").isNull());
    assertEquals(11, f.read().get("history").size());
    f.act("CLOSE", 200);
    f.act("ARCHIVE", 200);
  }

  @Test
  void repeatExportRequiresSameRecipient() throws Exception {
    var f = new ThreadFixture();
    f.act("APPROVE", 200);
    f.act("EXPORT", 200);
    f.a.send(
      put(f.contacts + "/" + f.person).header("X-Version", 1),
      PERSON.replace("Lead@", "alternate@"),
      200
    );
    assertEquals("DRAFT", f.read().get("review").asText());
    f.act("EXPORT", 400);
    f.act("CONTACTED", 400);
    f.act("APPROVE", 200);
    f.act("EXPORT", 200);
    assertEquals("NOT_CONTACTED", f.read().get("status").asText());
  }

  @Test
  void concurrentReview() throws Exception {
    var f = new ThreadFixture();
    try (var pool = Executors.newFixedThreadPool(2)) {
      String token = json
        .readTree(f.a.call(get("/api/csrf"), 200))
        .get("token")
        .asText();
      Callable<Integer> task = () ->
        mvc
          .perform(
            post(f.path)
              .session(f.a.session)
              .header("X-CSRF-TOKEN", token)
              .header("X-Version", 1)
              .contentType("application/json")
              .content("{\"action\":\"APPROVE\"}")
          )
          .andReturn()
          .getResponse()
          .getStatus();
      var results = pool.invokeAll(List.of(task, task));
      assertEquals(
        Set.of(200, 412),
        Set.of(results.get(0).get(), results.get(1).get())
      );
    }
  }

  @Test
  void retirement() throws Exception {
    for (String action : List.of("DEACTIVATE", "DELETE")) {
      var f = new ThreadFixture();
      var a = f.a;
      Browser second = new Browser();
      second.login(f.email, PASS, 204);
      var owner = db.queryForObject(
        "select id from accounts where email=?",
        UUID.class,
        f.email
      );
      a.send(
        put("/api/profile"),
        "{\"firstName\":\"Test\",\"lastName\":\"Demo\",\"years\":1,\"experience\":[]}",
        200
      );
      a.send(
        put("/api/preferences"),
        "{\"titles\":\"Dev\",\"mode\":\"ANY\"}",
        200
      );
      String job = json
        .readTree(
          a.send(
            post("/api/jobs?company=" + f.company),
            "{\"title\":\"Dev\",\"availability\":\"OPEN\"}",
            200
          )
        )
        .asText();
      a.send(
        put("/api/jobs/" + job + "/application").header("X-Version", 0),
        "{\"stage\":\"SAVED\",\"contacts\":[\"" + f.person + "\"]}",
        200
      );
      f.act("APPROVE", 200);
      f.act("EXPORT", 200);
      f.act("CONTACTED", 200);
      f.act("DECLINED", 200);
      String payload = json.writeValueAsString(
        Map.of("password", PASS, "confirmation", action)
      );
      a.send(
        post("/api/account/retire"),
        payload.replace(PASS, "incorrect"),
        400
      );
      a.send(post("/api/account/retire"), payload, 200);
      assertTrue(a.session.isInvalid());
      second.call(get("/api/me"), 401);
      new Browser().login(f.email, PASS, 401);
      assertEquals(action.equals("DELETE") ? 1 : 0,db.queryForObject("select count(*) from account_deletion_ledger where account=?",Integer.class,owner));
      if (action.equals("DELETE")) {
        for (String table : List.of(
          "profiles",
          "preferences",
          "companies",
          "suppression",
          "contacts"
        ))
          assertEquals(
            0,
            db.queryForObject(
              "select count(*) from " + table + " where owner=?",
              Integer.class,
              owner
            )
          );
        for (String table : List.of(
          "applications",
          "opportunities",
          "conversations",
          "application_contacts"
        ))
          assertEquals(
            0,
            db.queryForObject(
              "select count(*) from " + table + " where company=?::uuid",
              Integer.class,
              f.company
            )
          );
        assertEquals(
          0,
          db.queryForObject(
            "select count(*) from outreach_history where conversation=?::uuid",
            Integer.class,
            f.path.substring(f.path.lastIndexOf('/') + 1)
          )
        );
        assertEquals(
          0,
          db.queryForObject(
            "select count(*) from transitions where job=?::uuid",
            Integer.class,
            job
          )
        );
        assertEquals(
          0,
          db.queryForObject(
            "select count(*) from invitations where email=?",
            Integer.class,
            f.email
          )
        );
      }
    }
  }
}
