package career;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
import java.nio.file.Files;
import java.nio.file.Path;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationVersion;
import org.junit.jupiter.api.Test;
import org.testcontainers.DockerClientFactory;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.utility.MountableFile;

class V7MigrationUpgradeTest {

  @Test
  void upgradesSyntheticV7DatabaseWithRestrictedRuntimeRole() throws Exception {
    assumeTrue(
      System.getenv("TEST_DB_URL") == null,
      "TEST_DB_URL bypasses the disposable Testcontainers migration drill"
    );
    assumeTrue(
      DockerClientFactory.instance().isDockerAvailable(),
      "No Docker engine is available for the V7-to-current migration drill"
    );

    Path upgradeScript = Path.of(System.getProperty("user.dir"), "scripts", "upgrade-roles.sql");
    if (!Files.isRegularFile(upgradeScript)) {
      upgradeScript = Path.of(System.getProperty("user.dir"), "..", "scripts", "upgrade-roles.sql").normalize();
    }
    assertTrue(Files.isRegularFile(upgradeScript), "the existing-volume role upgrade script must be present");

    try (
      var pg = new PostgreSQLContainer<>("postgres:17.12")
        .withDatabaseName("career")
        .withUsername("career")
        .withPassword("synthetic-bootstrap-password")
        .withEnv("DB_BOOTSTRAP_PASSWORD", "synthetic-bootstrap-password")
        .withEnv("MIGRATION_PASSWORD", "synthetic-migration-password")
        .withEnv("RUNTIME_PASSWORD", "synthetic-runtime-password")
        .withCopyFileToContainer(
          MountableFile.forHostPath(upgradeScript.toAbsolutePath().toString()),
          "/tmp/upgrade-roles.sql"
        )
    ) {
      pg.start();

      var v7 = Flyway.configure()
        .dataSource(pg.getJdbcUrl(), "career", pg.getPassword())
        .target(MigrationVersion.fromVersion("7"))
        .load();
      v7.migrate();
      assertEquals(MigrationVersion.fromVersion("7"), v7.info().current().getVersion());

      try (
        var connection = DriverManager.getConnection(
          pg.getJdbcUrl(),
          "career",
          pg.getPassword()
        );
        var statement = connection.createStatement()
      ) {
        statement.execute(
          "insert into accounts(email,password_hash) values ('sprint04-upgrade@example.com','synthetic-fixture-only')"
        );
      }

      var roleUpgrade = pg.execInContainer(
        "sh",
        "-c",
        "export MIGRATION_PASSWORD=synthetic-migration-password " +
          "RUNTIME_PASSWORD=synthetic-runtime-password " +
          "DB_BOOTSTRAP_PASSWORD=synthetic-bootstrap-password; " +
          "exec psql -v ON_ERROR_STOP=1 -U career -d career -f /tmp/upgrade-roles.sql"
      );
      assertEquals(
        0,
        roleUpgrade.getExitCode(),
        "existing-volume role conversion script must succeed: stdout=" +
          roleUpgrade.getStdout() + "; stderr=" + roleUpgrade.getStderr()
      );
      var demoteLegacyOwner = pg.execInContainer(
        "sh",
        "-c",
        "PGPASSWORD=synthetic-bootstrap-password psql -h 127.0.0.1 -v ON_ERROR_STOP=1 " +
          "-U postgres -d career -c 'select current_user,session_user,rolsuper from pg_roles where rolname=current_user' " +
          "-c 'alter role career nosuperuser nocreatedb nocreaterole nologin'"
      );
      assertEquals(
        0,
        demoteLegacyOwner.getExitCode(),
        "separate bootstrap connection must demote the legacy owner: stdout=" +
          demoteLegacyOwner.getStdout() + "; stderr=" + demoteLegacyOwner.getStderr()
      );

      var current = Flyway.configure()
        .dataSource(pg.getJdbcUrl(), "career_migrator", "synthetic-migration-password")
        .load();
      current.migrate();
      assertEquals(MigrationVersion.fromVersion("11"), current.info().current().getVersion());

      try (
        var connection = DriverManager.getConnection(
          pg.getJdbcUrl(),
          "career_migrator",
          "synthetic-migration-password"
        );
        var statement = connection.createStatement();
        ResultSet result = statement.executeQuery(
          """
          select
            pg_get_userbyid(p.proowner)='career_migrator',
            has_table_privilege('career_runtime','public.suppression_keyring','select'),
            exists(select from pg_proc x where x.prosecdef and has_function_privilege('public',x.oid,'execute')),
            exists(select from public.accounts where email='sprint04-upgrade@example.com'),
            to_regclass('public.account_deletion_ledger') is not null
          from pg_proc p where p.proname='retire_account'
          """
        )
      ) {
        assertTrue(result.next());
        assertTrue(result.getBoolean(1), "migration role must own the account-retirement routine");
        assertFalse(result.getBoolean(2), "runtime role must not read suppression keys");
        assertFalse(result.getBoolean(3), "PUBLIC must not execute SECURITY DEFINER routines");
        assertTrue(result.getBoolean(4), "the V7 account row must survive the schema upgrade");
        assertTrue(result.getBoolean(5), "the current deletion ledger must exist after upgrade");
      }
    }
  }
}
