package career.companies;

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
@RequestMapping("/api/companies")
public class Companies {

  final Identity auth;
  final JdbcTemplate db;

  public Companies(Identity auth, JdbcTemplate db) {
    this.auth = auth;
    this.db = db;
  }

  record Company(
    @NotBlank @Size(max = 150) String name,
    @NotBlank @Size(max = 500) String website,
    @Size(max = 150) String industry,
    @Size(max = 150) String location,
    @Size(max = 4000) String reason,
    @Size(max = 4000) String notes,
    @NotNull
    @Pattern(
      regexp = "DISCOVERED|RESEARCHING|INTERESTED|NOT_INTERESTED|ARCHIVED"
    )
    String status
  ) {}

  static String domain(String website) {
    var uri = java.net.URI.create(website);
    String host = uri.getHost();
    if (
      uri.getScheme() == null ||
      uri.getPort() > 65535 ||
      host == null ||
      uri.getUserInfo() != null ||
      !Set.of("https", "http").contains(uri.getScheme())
    ) throw new IllegalArgumentException();
    host = host
      .toLowerCase(Locale.ROOT)
      .replaceFirst("^www[.]", "")
      .replaceFirst("[.]$", "");
    if (
      !host.matches("[a-z0-9.-]+[.][a-z]{2,63}") || host.length() > 253
    ) throw new IllegalArgumentException();
    return host;
  }

  @GetMapping
  public Object list(
    Principal p,
    @RequestParam(defaultValue = "0") int page,
    @RequestParam(defaultValue = "20") int size,
    @RequestParam(defaultValue = "") String q,
    @RequestParam(defaultValue = "") String status
  ) {
    if (
      page < 0 || page > 100000 || size < 1 || size > 50 || q.length() > 150
    ) throw new IllegalArgumentException();
    return db.queryForList(
      """
      select c.id,c.name,c.status,c.domain,c.industry,c.location,count(t.id) as contacts
      from companies c left join contacts t on t.company=c.id where c.owner=?
      and (?='' or c.status=?) and strpos(lower(concat_ws(' ',c.name,c.industry,c.domain,c.location)),lower(?))>0
      group by c.id order by c.updated_at desc,c.id limit ? offset ?
      """,
      auth.owner(p),
      status,
      status,
      q,
      size,
      size * page
    );
  }

  @GetMapping("/counts")
  public Object counts(Principal p) {
    return db.queryForMap(
      "select count(distinct c.id) companies,count(t.id) contacts from companies c left join contacts t on t.company=c.id where c.owner=?",
      auth.owner(p)
    );
  }

  @GetMapping("/{id}")
  public Object detail(Principal p, @PathVariable UUID id) {
    return db
      .queryForList(
        "select id,version,name,website,industry,location,reason,notes,status from companies where owner=? and id=?",
        auth.owner(p),
        id
      )
      .stream()
      .findFirst()
      .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
  }

  @PostMapping
  public UUID add(Principal p, @Valid @RequestBody Company c) {
    return db.queryForObject(
      "insert into companies(owner,name,domain,website,industry,location,reason,notes,status) values(?,?,?,?,?,?,?,?,?) returning id",
      UUID.class,
      auth.owner(p),
      c.name,
      domain(c.website),
      c.website,
      c.industry,
      c.location,
      c.reason,
      c.notes,
      c.status
    );
  }

  @org.springframework.transaction.annotation.Transactional
  @PutMapping("/{id}")
  public void edit(
    @RequestHeader(value = "X-Version", required = false) Long version,
    Principal p,
    @PathVariable UUID id,
    @Valid @RequestBody Company c
  ) {
    career.Revision.check(
      db,
      version,
      "select version from companies where id=? and owner=?",
      id,
      auth.owner(p)
    );
    if (
      db.update(
        "update companies set version=version+1,name=?,domain=?,website=?,industry=?,location=?,reason=?,notes=?,status=? where owner=? and id=?",
        c.name,
        domain(c.website),
        c.website,
        c.industry,
        c.location,
        c.reason,
        c.notes,
        c.status,
        auth.owner(p),
        id
      ) == 0
    ) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
  }
}
