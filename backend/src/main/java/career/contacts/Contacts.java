package career.contacts;

import career.identity.Identity;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.security.Principal;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/companies/{company}/contacts")
public class Contacts {

  final Identity auth;
  final JdbcTemplate db;

  public Contacts(Identity auth, JdbcTemplate db) {
    this.auth = auth;
    this.db = db;
  }

  enum Role {
    RECRUITER,
    TALENT_ACQUISITION,
    HUMAN_RESOURCES,
    ENGINEERING_MANAGER,
    TECHNICAL_LEAD,
    HEAD_OF_ENGINEERING,
    CTO,
    OTHER,
  }

  record Contact(
    Role role,
    @Size(max = 1000) String relevance,
    @Size(max = 1000) String evidence,
    @PastOrPresent java.time.LocalDate observed,
    @NotBlank @Size(max = 150) String name,
    @Size(max = 150) String title,
    @Size(max = 500)
    @Pattern(regexp = "https://(www[.])?linkedin[.]com/in/[A-Za-z0-9_.-]+/?")
    String linkedin,
    @Email @Size(max = 254) String email,
    @NotBlank @Size(max = 150) String source,
    @NotNull @Pattern(regexp = "UNVERIFIED|INVALID") String verification,
    @NotNull @Pattern(regexp = "UNKNOWN|EMAIL|LINKEDIN") String preference,
    @NotNull Boolean blocked,
    @Size(max = 4000) String notes
  ) {
    Contact {
      if (role == null) role = Role.OTHER;
      if (evidence != null) {
        var uri = java.net.URI.create(evidence);
        if (
          !"https".equals(uri.getScheme()) ||
          uri.getHost() == null ||
          uri.getUserInfo() != null
        ) throw new IllegalArgumentException();
      }
    }
  }

  static final String OWN = "select id from companies where id=? and owner=?";

  static ResponseStatusException missing() {
    return new ResponseStatusException(HttpStatus.NOT_FOUND);
  }

  @GetMapping
  public Object list(Principal p, @PathVariable UUID company) {
    if (db.queryForList(OWN, company, auth.owner(p)).isEmpty()) throw missing();
    return db.queryForList(
      "select id,version,role,relevance,evidence,observed::text,provenance,name,title,linkedin,email,source,verification,preference,blocked,notes from contacts where company in (" +
        OWN +
        ") order by created_at",
      company,
      auth.owner(p)
    );
  }

  @PostMapping
  public UUID add(
    Principal p,
    @PathVariable UUID company,
    @Valid @RequestBody Contact c
  ) {
    return db
      .query(
        "insert into contacts(role,relevance,evidence,observed,name,title,linkedin,email,source,verification,preference,blocked,notes,company) select ?,?,?,?,?,?,?,?,?,?,?,?,?,id from companies where id=? and owner=? returning id",
        (r, i) -> r.getObject(1, UUID.class),
        c.role.name(),
        c.relevance,
        c.evidence,
        c.observed,
        c.name,
        c.title,
        c.linkedin,
        c.email,
        c.source,
        c.verification,
        c.preference,
        c.blocked,
        c.notes,
        company,
        auth.owner(p)
      )
      .stream()
      .findFirst()
      .orElseThrow(Contacts::missing);
  }

  @org.springframework.transaction.annotation.Transactional
  @PutMapping("/{id}")
  public void edit(
    @RequestHeader(value = "X-Version", required = false) Long version,
    Principal p,
    @PathVariable UUID company,
    @PathVariable UUID id,
    @Valid @RequestBody Contact c
  ) {
    career.Revision.check(
      db,
      version,
      "select version from contacts where id=? and company in (" + OWN + ")",
      id,
      company,
      auth.owner(p)
    );
    if (
      db.update(
        "update contacts set version=version+1,role=?,relevance=?,evidence=?,observed=?,name=?,title=?,linkedin=?,email=?,source=?,verification=?,preference=?,blocked=?,notes=? where id=? and company in (" +
          OWN +
          ")",
        c.role.name(),
        c.relevance,
        c.evidence,
        c.observed,
        c.name,
        c.title,
        c.linkedin,
        c.email,
        c.source,
        c.verification,
        c.preference,
        c.blocked,
        c.notes,
        id,
        company,
        auth.owner(p)
      ) == 0
    ) throw missing();
  }

  @org.springframework.transaction.annotation.Transactional
  @DeleteMapping("/{id}")
  public void remove(
    @RequestHeader(value = "X-Version", required = false) Long version,
    Principal p,
    @PathVariable UUID company,
    @PathVariable UUID id
  ) {
    career.Revision.check(
      db,
      version,
      "select version from contacts where id=? and company in (" + OWN + ")",
      id,
      company,
      auth.owner(p)
    );
    if (
      db.update(
        "delete from contacts where id=? and company in (" + OWN + ")",
        id,
        company,
        auth.owner(p)
      ) == 0
    ) throw missing();
  }
}
