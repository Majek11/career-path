package career.outreach;

import static career.outreach.Templates.Kind;

import career.identity.Identity;
import tools.jackson.databind.*;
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
@RequestMapping("/api/outreach")
public class Outreach {

  final Identity auth;
  final JdbcTemplate db;
  final ObjectMapper json;

  public Outreach(Identity auth, JdbcTemplate db, ObjectMapper json) {
    this.auth = auth;
    this.db = db;
    this.json = json;
  }

  enum Channel {
    EMAIL,
    LINKEDIN,
  }

  enum Action {
    EDIT,
    APPROVE,
    EXPORT,
    DISCARD,
    CONTACTED,
    REPLIED,
    INTERESTED,
    DECLINED,
    SCHEDULE,
    FOLLOW_UP,
    CLOSE,
    ARCHIVE,
  }

  record Start(
    @NotNull UUID company,
    @NotNull UUID contact,
    UUID job,
    @NotNull Channel channel,
    @NotNull Kind template,
    @Size(max = 2000) String context
  ) {}

  record Change(
    @NotNull Action action,
    @Size(max = 200) @Pattern(regexp = "[^\\r\\n]*") String subject,
    @Size(max = 8000) String body,
    @Size(max = 2000) String context,
    @Size(max = 4000) String response,
    LocalDate next,
    Kind template
  ) {}

  static ResponseStatusException missing() {
    return new ResponseStatusException(HttpStatus.NOT_FOUND);
  }

  static void require(boolean valid) {
    if (!valid) throw new IllegalArgumentException();
  }

  private Map<String, Object> one(String sql, Object... args) {
    return db
      .queryForList(sql, args)
      .stream()
      .findFirst()
      .orElseThrow(Outreach::missing);
  }

  @GetMapping("/contacts")
  public Object contacts(Principal p) {
    return db.queryForList(
      """
      select t.id,t.company,c.name as employer,t.name,t.role,t.title,t.email,t.linkedin,t.preference,t.blocked,t.verification,t.provenance,t.source,t.evidence,t.relevance,t.observed::text
      from contacts t join companies c on c.id=t.company where t.owner=? order by t.name,t.id
      """,
      auth.owner(p)
    );
  }

  @GetMapping("/options/{company}")
  public Object options(Principal p, @PathVariable UUID company) {
    return db.queryForList(
      """
      select o.id,o.posting->>'title' as title,a.stage from opportunities o join companies c on c.id=o.company
      left join applications a on a.job=o.id where c.owner=? and c.id=? order by o.first_seen desc limit 50
      """,
      auth.owner(p),
      company
    );
  }

  @GetMapping
  public Object list(Principal p) {
    return db.queryForList(
      """
      select v.id,c.name as employer,t.name as person,v.subject,v.channel,v.review,v.status,v.archived,v.next_follow_up::text as due
      from conversations v join companies c on c.id=v.company left join contacts t on t.id=v.contact
      where c.owner=? order by v.archived,v.next_follow_up nulls last,v.updated_at desc
      """,
      auth.owner(p)
    );
  }

  @GetMapping("/{id}")
  public JsonNode detail(Principal p, @PathVariable UUID id) throws Exception {
    var row = one(
      """
      select (to_jsonb(v)||jsonb_build_object('employer',c.name,'person',t.name,'blocked',coalesce(t.blocked,true),
      'preference',t.preference,'verification',t.verification,'role',t.role,'opening',j.posting->>'title','stage',a.stage,
      'history',(select jsonb_agg(h.snapshot order by h.version desc) from outreach_history h where h.conversation=v.id)))::text as data
      from conversations v join companies c on c.id=v.company left join contacts t on t.id=v.contact
      left join opportunities j on j.id=v.job left join applications a on a.job=v.job
      where v.id=? and c.owner=?
      """,
      id,
      auth.owner(p)
    );
    return json.readTree((String) row.get("data"));
  }

  // Take contact first, matching the contact-change trigger's lock order.
  private Map<String, Object> context(
    UUID owner,
    UUID company,
    UUID contact,
    UUID job
  ) {
    var data = one(
      """
      select t.id,t.name as person,t.email,t.linkedin,t.preference,t.verification,t.blocked,t.role,c.name as employer,
      o.posting->>'title' as opening,concat_ws(' ',f.body->>'firstName',f.body->>'lastName') as sender,
      f.body->>'headline' as headline,f.body->>'skills' as skills,f.body->>'portfolio' as portfolio,
      f.body->>'github' as github,f.body->>'linkedin' as profile
      from contacts t join companies c on c.id=t.company left join profiles f on f.owner=c.owner
      left join opportunities o on o.company=c.id and o.id=?
      where c.owner=? and c.id=? and t.id=? for update of t
      """,
      job,
      owner,
      company,
      contact
    );
    if (job != null && data.get("opening") == null) throw missing();
    return data;
  }

  static String recipient(Map<String, Object> t, String channel) {
    String pref = (String) t.get("preference");
    if (
      Boolean.TRUE.equals(t.get("blocked")) ||
      !(pref.equals("UNKNOWN") || pref.equals(channel)) ||
      (channel.equals("EMAIL") && "INVALID".equals(t.get("verification")))
    ) throw new ResponseStatusException(HttpStatus.FORBIDDEN);
    return (String) t.get(channel.equals("EMAIL") ? "email" : "linkedin");
  }

  @PostMapping
  @Transactional
  public UUID create(Principal p, @Valid @RequestBody Start s) {
    var t = context(auth.owner(p), s.company, s.contact, s.job);
    require(s.template != Kind.NO_RESPONSE && s.template != Kind.CONVERSATION);
    String address = recipient(t, s.channel.name());
    var message = Templates.render(s.template, t, s.context);
    return db.queryForObject(
      """
      insert into conversations(company,contact,job,channel,recipient,template,subject,body,context)
      values (?,?,?,?,?,?,?,?,?) returning id
      """,
      UUID.class,
      s.company,
      s.contact,
      s.job,
      s.channel.name(),
      address,
      s.template.name(),
      message.subject(),
      message.body(),
      s.context
    );
  }

  @PostMapping("/{id}")
  @Transactional
  public Object change(
    Principal p,
    @PathVariable UUID id,
    @RequestHeader("X-Version") long expected,
    @Valid @RequestBody Change cmd
  ) {
    UUID owner = auth.owner(p);
    var ref = one(
      "select company,contact,job from conversations where id=? and company in (select id from companies where owner=?)",
      id,
      owner
    );
    var t = context(
      owner,
      (UUID) ref.get("company"),
      (UUID) ref.get("contact"),
      (UUID) ref.get("job")
    );
    var v = one("select * from conversations where id=? for update", id);
    if (
      !Objects.equals(v.get("version"), expected)
    ) throw new ResponseStatusException(HttpStatus.PRECONDITION_FAILED);
    require(!Boolean.TRUE.equals(v.get("archived")));
    String review = (String) v.get("review"),
      status = (String) v.get("status");
    boolean contacted = !status.equals("NOT_CONTACTED"),
      ended = Set.of("CLOSED", "DECLINED").contains(status);
    if (ended) require(cmd.action == Action.ARCHIVE);
    if (
      !Set.of(
        Action.ARCHIVE,
        Action.CLOSE,
        Action.DECLINED,
        Action.DISCARD,
        Action.REPLIED
      ).contains(cmd.action)
    ) {
      String current = recipient(t, (String) v.get("channel"));
      if (cmd.action == Action.APPROVE || cmd.action == Action.EXPORT) require(
        current != null &&
          !current.isBlank() &&
          current.equals(v.get("recipient"))
      );
    }
    switch (cmd.action) {
      case EDIT -> {
        require(
          Set.of("DRAFT", "APPROVED").contains(review) &&
            cmd.subject != null &&
            !cmd.subject.isBlank() &&
            cmd.body != null &&
            !cmd.body.isBlank()
        );
        v.put("subject", cmd.subject);
        v.put("body", cmd.body);
        v.put("context", cmd.context);
        v.put("review", "DRAFT");
      }
      case APPROVE -> {
        require(review.equals("DRAFT"));
        v.put("review", "APPROVED");
      }
      case EXPORT -> {
        require(review.equals("APPROVED") || review.equals("EXPORTED"));
        if (review.equals("EXPORTED")) return Map.of(
          "subject",
          v.get("subject"),
          "body",
          v.get("body")
        );
        v.put("review", "EXPORTED");
      }
      case DISCARD -> {
        require(Set.of("DRAFT", "APPROVED").contains(review));
        v.put("review", "DISCARDED");
      }
      case CONTACTED -> {
        require(review.equals("EXPORTED"));
        // Exactly one manual contact record per exported draft.
        require(
          !db.queryForObject(
            """
            select exists(select 1 from outreach_history where conversation=? and snapshot->>'event'='CONTACTED'
            and version>(select max(version) from outreach_history where conversation=? and snapshot->>'event'='EXPORT'))
            """,
            Boolean.class,
            id,
            id
          )
        );
        v.put("status", "CONTACTED");
        v.put("next_follow_up", cmd.next);
      }
      case FOLLOW_UP -> {
        require(contacted && Set.of("EXPORTED", "DISCARDED").contains(review));
        require(
          (cmd.template == Kind.NO_RESPONSE && status.equals("CONTACTED")) ||
            (cmd.template == Kind.CONVERSATION &&
              Set.of("REPLIED", "INTERESTED").contains(status))
        );
        var message = Templates.render(cmd.template, t, cmd.context);
        v.put("subject", message.subject());
        v.put("body", message.body());
        v.put("template", cmd.template.name());
        v.put("context", cmd.context);
        v.put("review", "DRAFT");
      }
      case SCHEDULE -> {
        require(contacted);
        v.put("next_follow_up", cmd.next);
      }
      case REPLIED, INTERESTED, DECLINED -> {
        require(contacted);
        v.put("status", cmd.action.name());
        v.put("response", cmd.response);
        v.put("next_follow_up", null);
        if (
          cmd.action == Action.DECLINED ||
          "NO_RESPONSE".equals(v.get("template"))
        ) v.put("review", "DISCARDED");
      }
      case CLOSE, ARCHIVE -> {
        if (cmd.action == Action.ARCHIVE) v.put("archived", true);
        else v.put("status", "CLOSED");
        v.put("next_follow_up", null);
        if (!review.equals("EXPORTED")) v.put("review", "DISCARDED");
      }
    }
    db.update(
      """
      update conversations set subject=?,body=?,context=?,template=?,review=?,status=?,next_follow_up=?,response=?,archived=?,event=? where id=?
      """,
      v.get("subject"),
      v.get("body"),
      v.get("context"),
      v.get("template"),
      v.get("review"),
      v.get("status"),
      v.get("next_follow_up"),
      v.get("response"),
      v.get("archived"),
      cmd.action.name(),
      id
    );
    if (cmd.action == Action.DECLINED) db.update(
      "update contacts set blocked=true,version=version+1 where id=?",
      t.get("id")
    );
    if (cmd.action == Action.EXPORT) return Map.of(
      "subject",
      v.get("subject"),
      "body",
      v.get("body")
    );
    return Map.of("ok", true);
  }
}
