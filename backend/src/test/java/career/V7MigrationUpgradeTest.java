package career;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationVersion;
import org.junit.jupiter.api.Test;
import org.testcontainers.DockerClientFactory;
import org.testcontainers.containers.PostgreSQLContainer;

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

    try (
      var pg = new PostgreSQLContainer<>("postgres:17.12")
        .withDatabaseName("career")
        .withUsername("career_bootstrap")
        .withPassword("synthetic-bootstrap-password")
    ) {
      pg.start();
      try (
        var admin = DriverManager.getConnection(
          pg.getJdbcUrl(),
          pg.getUsername(),
          pg.getPassword()
        );
        Statement statement = admin.createStatement()
      ) {
        statement.execute(
          "create role career_migrator login nosuperuser nocreatedb nocreaterole password 'synthetic-migration-password'"
        );
        statement.execute(
          "create role career_runtime login nosuperuser nocreatedb nocreaterole password 'synthetic-runtime-password'"
        );
        statement.execute("alter database career owner to career_migrator");
        statement.execute("revoke create on schema public from public");
        statement.execute(
          "grant connect on database career to career_migrator,career_runtime"
        );
      }

      var v7 = Flyway.configure()
        .dataSource(pg.getJdbcUrl(), "career_migrator", "synthetic-migration-password")
        .target(MigrationVersion.fromVersion("7"))
        .load();
      v7.migrate();
      assertEquals(MigrationVersion.fromVersion("7"), v7.info().current().getVersion());

      try (
        var connection = DriverManager.getConnection(
          pg.getJdbcUrl(),
          "career_migrator",
          "synthetic-migration-password"
        );
        var statement = connection.createStatement()
      ) {
        statement.execute(
          "insert into accounts(email,password_hash) values ('sprint04-upgrade@example.com','synthetic-fixture-only')"
        );
      }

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
