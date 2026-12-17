package career;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.server.ResponseStatusException;

public final class Revision {

  private Revision() {}

  // Queries are module constants. Hold the lock through the enclosing transaction.
  public static void check(
    JdbcTemplate db,
    Long expected,
    String sql,
    Object... args
  ) {
    var current = db
      .queryForList(sql + " for update", Long.class, args)
      .stream()
      .findFirst()
      .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    if (!current.equals(expected)) throw new ResponseStatusException(
      HttpStatus.PRECONDITION_FAILED
    );
  }
}
