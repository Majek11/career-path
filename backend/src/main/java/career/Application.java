package career;

import org.springframework.boot.*;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@SpringBootApplication
@RestControllerAdvice
public class Application {

  public static void main(String[] args) throws Exception {
    if (java.util.Arrays.equals(args,new String[] { "healthcheck" })) {
      var request=java.net.http.HttpRequest.newBuilder()
        .uri(java.net.URI.create("http://127.0.0.1:8080/actuator/health/readiness"))
        .timeout(java.time.Duration.ofSeconds(3)).GET().build();
      var response=java.net.http.HttpClient.newHttpClient().send(request,java.net.http.HttpResponse.BodyHandlers.discarding());
      if(response.statusCode()!=200) System.exit(1);
      return;
    }
    if(args.length>0 && (args[0].equals("export-deletions") || args[0].equals("reconcile-deletions"))) {
      DeletionLedger.run(args);
      return;
    }
    // The startup preflight uses DriverManager before Spring can resolve application.properties.
    // Require the same explicit URL here so misconfiguration fails with an actionable message.
    String url = required("DB_URL");
    if (java.util.Arrays.equals(args, new String[] { "migrate" })) {
      String migrator = required("MIGRATION_USER");
      String password = required("MIGRATION_PASSWORD");
      var flyway = org.flywaydb.core.Flyway.configure()
        .dataSource(url, migrator, password)
        .load();
      flyway.migrate();
      byte[] suppressionKey = key("SUPPRESSION_HMAC_KEY");
      byte[] actionKey = key("ACCOUNT_RETIRE_KEY");
      short suppressionVersion = version("SUPPRESSION_KEY_VERSION");
      short actionVersion = version("ACCOUNT_RETIRE_KEY_VERSION");
      try (
        var connection = java.sql.DriverManager.getConnection(url,migrator,password);
        var suppression = connection.prepareStatement(
          "insert into suppression_keyring(version,secret) values (?,?) on conflict do nothing"
        );
        var action = connection.prepareStatement(
          "insert into account_action_keyring(version,secret) values (?,?) on conflict do nothing"
        )
      ) {
        suppression.setShort(1,suppressionVersion);
        suppression.setBytes(2,suppressionKey);
        suppression.executeUpdate();
        action.setShort(1,actionVersion);
        action.setBytes(2,actionKey);
        action.executeUpdate();
        try (var verify = connection.prepareStatement(
          "select exists(select from suppression_keyring where version=? and secret=?) and exists(select from account_action_keyring where version=? and secret=?)"
        )) {
          verify.setShort(1,suppressionVersion);
          verify.setBytes(2,suppressionKey);
          verify.setShort(3,actionVersion);
          verify.setBytes(4,actionKey);
          try (var result=verify.executeQuery()) {
            if (!result.next() || !result.getBoolean(1))
              throw new IllegalStateException("Security key version conflict");
          }
        }
        try (var rekey=connection.createStatement()) { rekey.execute("select rekey_suppression()"); }
      }
      return;
    }
    if (
      System.getenv("MIGRATION_PASSWORD") != null ||
      System.getenv("MIGRATION_USER") != null ||
      System.getenv("SPRING_FLYWAY_PASSWORD") != null
    ) throw new IllegalStateException(
      "Remove migration settings before serving"
    );
    String dbPassword = required("DB_PASSWORD");
    try (
      var connection = java.sql.DriverManager.getConnection(
        url,
        System.getenv().getOrDefault("DB_USER", "career_runtime"),
        dbPassword
      );
      var stmt = connection.createStatement();
      var result = stmt.executeQuery(
        """
        select current_user='career_runtime' and not rolsuper and not rolcreaterole and not rolcreatedb
         and not has_schema_privilege('public','CREATE')
         and not has_table_privilege('accounts','DELETE')
         and has_table_privilege('conversations','INSERT')
         and not has_table_privilege('suppression_keyring','SELECT')
         and not has_table_privilege('account_action_keyring','SELECT')
         and has_function_privilege('security_keys_ready()','EXECUTE')
         from pg_roles where rolname=current_user
        """
      )
    ) {
      if (
        !result.next() || !result.getBoolean(1)
      ) throw new IllegalStateException("Restricted runtime role required");
      try (var keys=connection.createStatement().executeQuery("select security_keys_ready()")) {
        if (!keys.next() || !keys.getBoolean(1)) throw new IllegalStateException("Security keys are not provisioned");
      }
    }
    SpringApplication.run(Application.class, args);
  }

  private static String required(String name) {
    String value=System.getenv(name);
    if(value==null || value.isBlank()) throw new IllegalStateException("Missing required setting: " + name);
    return value;
  }

  private static byte[] key(String name) {
    String value=required(name);
    if(!value.matches("[a-fA-F0-9]{64,128}")) throw new IllegalStateException("Invalid security key setting");
    return java.util.HexFormat.of().parseHex(value);
  }

  private static short version(String name) {
    try { short value=Short.parseShort(required(name)); if(value<1) throw new NumberFormatException(); return value; }
    catch(NumberFormatException e) { throw new IllegalStateException("Invalid security key version"); }
  }

  @ExceptionHandler(DataIntegrityViolationException.class)
  @ResponseStatus(HttpStatus.CONFLICT)
  void conflict() {}

  @ExceptionHandler(IllegalArgumentException.class)
  @ResponseStatus(HttpStatus.BAD_REQUEST)
  void invalid() {}
}
