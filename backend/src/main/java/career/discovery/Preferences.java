package career.discovery;

import career.identity.Identity;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.security.Principal;
import java.time.LocalDate;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/preferences")
public class Preferences {

  final Identity auth;
  final JdbcTemplate db;
  final ObjectMapper json;

  public Preferences(Identity auth, JdbcTemplate db, ObjectMapper json) {
    this.auth = auth;
    this.db = db;
    this.json = json;
  }

  record Search(
    @NotBlank @Size(max = 500) String titles,
    @Size(max = 500) String industries,
    @Size(max = 500) String locations,
    @NotNull @Pattern(regexp = "REMOTE|HYBRID|ONSITE|ANY") String mode,
    @Size(max = 500) String types,
    boolean relocate,
    @Size(max = 1000) String technologies,
    @Positive @Max(1000000000000L) Long salary,
    String currency
  ) {}

  @PutMapping
  public void put(
    @RequestHeader(value = "X-Version", defaultValue = "0") long version,
    Principal p,
    @Valid @RequestBody Search search
  ) throws Exception {
    if (
      (search.salary == null) != (search.currency == null)
    ) throw new IllegalArgumentException();
    if (search.currency != null) Currency.getInstance(search.currency);
    if (
      db.update(
        "insert into preferences(owner,body) values (?,?::jsonb) on conflict(owner) do update set body=excluded.body,version=preferences.version+1 where preferences.version=?",
        auth.owner(p),
        json.writeValueAsString(search),
        version
      ) == 0
    ) throw new ResponseStatusException(HttpStatus.PRECONDITION_FAILED);
  }

  @GetMapping
  public Object get(Principal p) throws Exception {
    return json.readTree(
      db.queryForObject(
        "select coalesce((select body||jsonb_build_object('version',version) from preferences where owner=?),'{}')::text",
        String.class,
        auth.owner(p)
      )
    );
  }
}
