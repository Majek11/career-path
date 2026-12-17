package career.discovery;

import career.Revision;
import career.identity.Identity;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.security.Principal;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/companies/{company}/board")
public class Boards {

  final Identity auth;
  final JdbcTemplate db;
  final JobDiscoveryProvider provider;
  final ObjectMapper json;

  public Boards(
    Identity auth,
    JdbcTemplate db,
    JobDiscoveryProvider provider,
    ObjectMapper json
  ) {
    this.auth = auth;
    this.db = db;
    this.provider = provider;
    this.json = json;
  }

  void own(UUID company, Principal p) {
    if (
      db
        .queryForList(
          "select id from companies where owner=? and id=?",
          auth.owner(p),
          company
        )
        .isEmpty()
    ) throw Jobs.missing();
  }

  @GetMapping
  public Object get(Principal p, @PathVariable UUID company) {
    own(company, p);
    return db
      .queryForList("select * from boards where company=?", company)
      .stream()
      .findFirst()
      .orElse(Map.of());
  }

  record Board(String source, String token) {}

  @PutMapping
  @Transactional
  public void save(
    Principal p,
    @PathVariable UUID company,
    @RequestBody Board board
  ) {
    own(company, p);
    if (
      !"GREENHOUSE".equals(board.source)
    ) throw new IllegalArgumentException();
    Greenhouse.destination(board.token);
    if (
      db.update(
        "insert into boards(company,source,token) values(?,?,?) on conflict do nothing",
        company,
        board.source,
        board.token
      ) == 0
    ) throw new ResponseStatusException(HttpStatus.CONFLICT);
  }

  @PostMapping("/refresh")
  @Transactional(rollbackFor = Exception.class)
  public Object refresh(
    Principal p,
    @PathVariable UUID company
  ) throws Exception {
    own(company, p);
    var tokens = db.queryForList(
      """
      update boards set attempted=clock_timestamp(),version=version+1 where company=?
      and (attempted is null or attempted<clock_timestamp()-interval '5 minutes') returning token
      """,
      String.class,
      company
    );
    if (tokens.isEmpty()) {
      if (
        db
          .queryForList("select company from boards where company=?", company)
          .isEmpty()
      ) throw Jobs.missing();
      throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS);
    }
    List<JobOpportunity> jobs;
    try {
      jobs = provider.snapshot(tokens.getFirst());
    } catch (JobDiscoveryProvider.Failure e) {
      db.update(
        "update boards set state=? where company=?",
        e.reason.name(),
        company
      );
      return get(p, company);
    }
    for (JobOpportunity j : jobs) {
      db.update(
        """
        insert into opportunities(company,source,external_id,posting,availability,synced)
        values(?,'GREENHOUSE',?,?::jsonb,'OPEN',now())
        on conflict(company,source,external_id) do update set posting=excluded.posting,
        last_seen=now(),synced=now(),availability='OPEN',version=opportunities.version+1
        """,
        company,
        j.externalId(),
        json.writeValueAsString(j)
      );
    }
    db.update(
      """
      update opportunities set availability='CLOSED',synced=now(),version=version+1
      where company=? and source='GREENHOUSE' and synced<now() and availability='OPEN'
      """,
      company
    );
    db.update(
      "update boards set state='COMPLETE',synced=now() where company=?",
      company
    );
    return get(p, company);
  }
}
