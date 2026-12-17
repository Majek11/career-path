package career.discovery;

import career.Revision;
import career.identity.Identity;
import com.fasterxml.jackson.databind.*;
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
@RequestMapping("/api/jobs")
public class Jobs {

  final JdbcTemplate db;
  final Identity auth;
  final ObjectMapper json;

  public Jobs(JdbcTemplate db, Identity auth, ObjectMapper json) {
    this.db = db;
    this.auth = auth;
    this.json = json;
  }

  static ResponseStatusException missing() {
    return new ResponseStatusException(HttpStatus.NOT_FOUND);
  }

  static final String FROM = """
  from opportunities o join companies c on o.company=c.id
  left join applications a on a.job=o.id
  left join preferences p on p.owner=c.owner left join profiles f on f.owner=c.owner
  cross join lateral (select alignment(p.body,f.body->>'skills',c.industry,o.posting) as evidence) m
  where c.owner=?
  """;

  List<JsonNode> rows(String sql, Object... args) {
    return db
      .queryForList(sql, String.class, args)
      .stream()
      .map(s -> {
        try {
          return json.readTree(s);
        } catch (java.io.IOException e) {
          throw new IllegalStateException();
        }
      })
      .toList();
  }

  @GetMapping
  public Object list(
    Principal user,
    @RequestParam(defaultValue = "0") int page,
    @RequestParam(defaultValue = "20") int size,
    @RequestParam(defaultValue = "") String q,
    @RequestParam(defaultValue = "") String stage,
    @RequestParam(defaultValue = "") String availability,
    @RequestParam(defaultValue = "false") boolean archived,
    @RequestParam(defaultValue = "false") boolean pipeline
  ) {
    if (
      page < 0 || page > 100000 || size < 1 || size > 50 || q.length() > 150
    ) throw new IllegalArgumentException();
    return rows(
      """
      select jsonb_build_object('id',o.id,'title',o.posting->>'title','company',c.name,'stage',a.stage,
      'availability',o.availability,'archived',o.archived,'match',m.evidence,'followUp',a.follow_up,'action',a.action)::text
      """ +
        FROM +
        """
        and (? or o.archived=?) and (not ? or a.job is not null)
        and (?='' or a.stage=?) and (?='' or o.availability=?)
        and strpos(lower(concat_ws(' ',c.name,o.posting->>'title',o.posting->>'location',o.posting->>'technologies')),lower(?))>0
        order by case when ? then a.follow_up end asc nulls last,(m.evidence->>'score')::int desc,o.first_seen desc,o.id limit ? offset ?
        """,
      auth.owner(user),
      pipeline,
      archived,
      pipeline,
      stage,
      stage,
      availability,
      availability,
      q,
      pipeline,
      size,
      page * size
    );
  }

  @GetMapping("/summary")
  public Object summary(Principal user) {
    return db.queryForMap(
      "select count(*) filter(where not o.archived) jobs,count(a.job) tracked " +
        FROM,
      auth.owner(user)
    );
  }

  @GetMapping("/{id}")
  public Object detail(Principal user, @PathVariable UUID id) {
    return rows(
      """
      select (to_jsonb(o)||jsonb_build_object('name',c.name,'match',m.evidence,
      'application',to_jsonb(a),'contacts',(select coalesce(jsonb_agg(contact),'[]') from application_contacts where job=o.id),
      'history',(select coalesce(jsonb_agg(t order by version desc),'[]') from transitions t where job=o.id)))::text
      """ +
        FROM +
        " and o.id=?",
      auth.owner(user),
      id
    )
      .stream()
      .findFirst()
      .orElseThrow(Jobs::missing);
  }

  @PostMapping
  public UUID add(
    Principal user,
    @RequestParam UUID company,
    @RequestBody @Valid JobOpportunity j
  ) throws Exception {
    return db
      .queryForList(
        """
        insert into opportunities(company,source,external_id,posting,availability)
        select id,'MANUAL',?,?::jsonb,? from companies where id=? and owner=? returning id
        """,
        UUID.class,
        j.externalId(),
        json.writeValueAsString(j),
        j.availability().name(),
        company,
        auth.owner(user)
      )
      .stream()
      .findFirst()
      .orElseThrow(Jobs::missing);
  }

  static final String OWN = "select id from companies where owner=?";

  @PutMapping("/{id}")
  @Transactional
  public void edit(
    Principal user,
    @PathVariable UUID id,
    @RequestHeader("X-Version") long version,
    @Valid @RequestBody JobOpportunity j
  ) throws Exception {
    Revision.check(
      db,
      version,
      "select version from opportunities where source='MANUAL' and id=? and company in (" +
        OWN +
        ")",
      id,
      auth.owner(user)
    );
    db.update(
      "update opportunities set posting=?::jsonb,external_id=?,availability=?,last_seen=now(),version=version+1 where id=?",
      json.writeValueAsString(j),
      j.externalId(),
      j.availability().name(),
      id
    );
  }

  @PutMapping("/{id}/archive")
  @Transactional
  public void archive(
    Principal user,
    @PathVariable UUID id,
    @RequestHeader("X-Version") long version,
    @RequestParam boolean archived
  ) {
    Revision.check(
      db,
      version,
      "select version from opportunities where id=? and company in (" +
        OWN +
        ")",
      id,
      auth.owner(user)
    );
    db.update(
      "update opportunities set archived=?,version=version+1 where id=?",
      archived,
      id
    );
  }

  enum Stage {
    SAVED,
    PREPARING,
    APPLIED,
    SCREENING,
    INTERVIEWING,
    OFFER,
    REJECTED,
    WITHDRAWN,
  }

  record Tracking(
    @NotNull Stage stage,
    @PastOrPresent LocalDate applied,
    @Size(max = 150) String method,
    @Size(max = 4000) String notes,
    @Size(max = 500) String action,
    LocalDate followUp,
    @NotNull @Size(max = 50) Set<@NotNull UUID> contacts
  ) {}

  @PutMapping("/{id}/application")
  @Transactional
  public void track(
    Principal user,
    @PathVariable UUID id,
    @RequestHeader("X-Version") long version,
    @Valid @RequestBody Tracking t
  ) {
    UUID company = db
      .queryForList(
        "select company from opportunities where id=? and company in (" +
          OWN +
          ") for update",
        UUID.class,
        id,
        auth.owner(user)
      )
      .stream()
      .findFirst()
      .orElseThrow(Jobs::missing);
    long current = db.queryForObject(
      "select coalesce((select version from applications where job=?),0)",
      Long.class,
      id
    );
    if (current != version) throw new ResponseStatusException(
      HttpStatus.PRECONDITION_FAILED
    );
    if (
      current == 0 && t.stage != Stage.SAVED
    ) throw new IllegalArgumentException();
    db.update(
      """
      insert into applications(job,company,stage,applied,method,notes,action,follow_up) values(?,?,?,?,?,?,?,?)
      on conflict(job) do update set stage=excluded.stage,applied=excluded.applied,method=excluded.method,
      notes=excluded.notes,action=excluded.action,follow_up=excluded.follow_up,version=applications.version+1
      """,
      id,
      company,
      t.stage.name(),
      t.applied,
      t.method,
      t.notes,
      t.action,
      t.followUp
    );
    db.update("delete from application_contacts where job=?", id);
    for (UUID contact : t.contacts)
      if (
        db.update(
          "insert into application_contacts select company,?,id from contacts where company=? and id=?",
          id,
          company,
          contact
        ) == 0
      ) throw missing();
  }
}
