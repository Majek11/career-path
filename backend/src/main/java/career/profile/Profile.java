package career.profile;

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
@RequestMapping("/api/profile")
public class Profile {

  final Identity auth;
  final JdbcTemplate db;
  final ObjectMapper json;

  public Profile(Identity auth, JdbcTemplate db, ObjectMapper json) {
    this.auth = auth;
    this.db = db;
    this.json = json;
  }

  record Role(
    @NotBlank @Size(max = 150) String company,
    @NotBlank @Size(max = 150) String position,
    @NotNull @PastOrPresent LocalDate started,
    @PastOrPresent LocalDate ended,
    boolean ongoing,
    @Size(max = 4000) String description
  ) {}

  record Bio(
    @NotBlank @Size(max = 100) String firstName,
    @NotBlank @Size(max = 100) String lastName,
    @Size(max = 200) String headline,
    @Size(max = 4000) String summary,
    @Size(max = 100) String country,
    @Size(max = 150) String location,
    @NotNull @Min(0) @Max(80) Integer years,
    @Size(max = 500)
    @org.hibernate.validator.constraints.URL(protocol = "https")
    String portfolio,
    @Size(max = 500)
    @org.hibernate.validator.constraints.URL(protocol = "https")
    String github,
    @Size(max = 500)
    @org.hibernate.validator.constraints.URL(protocol = "https")
    String linkedin,
    @Size(max = 1000) String skills,
    @NotNull @Size(max = 50) List<@NotNull @Valid Role> experience
  ) {}

  @PutMapping
  @Transactional
  public void save(
    @RequestHeader(value = "X-Version", defaultValue = "0") long version,
    Principal p,
    @Valid @RequestBody Bio bio
  ) throws Exception {
    UUID owner = auth.owner(p);
    for (String url : new String[] { bio.portfolio, bio.github, bio.linkedin })
      if (url != null) {
        var uri = java.net.URI.create(url);
        if (
          uri.getHost() == null ||
          uri.getUserInfo() != null ||
          !"https".equals(uri.getScheme())
        ) throw new IllegalArgumentException();
      }
    var data = json.valueToTree(bio);
    ((com.fasterxml.jackson.databind.node.ObjectNode) data).remove(
      "experience"
    );
    if (
      db.update(
        "insert into profiles(owner,body) values (?,?::jsonb) on conflict(owner) do update set body=excluded.body,version=profiles.version+1 where profiles.version=?",
        owner,
        data.toString(),
        version
      ) == 0
    ) throw new org.springframework.web.server.ResponseStatusException(
      org.springframework.http.HttpStatus.PRECONDITION_FAILED
    );
    db.update("delete from employment where owner=?", owner);
    int i = 0;
    for (Role r : bio.experience) {
      if (
        r.ongoing != (r.ended == null) ||
        (!r.ongoing && r.ended.isBefore(r.started))
      ) throw new IllegalArgumentException();
      db.update(
        "insert into employment values (?,?,?,?,?,?,?,?)",
        owner,
        i++,
        r.company,
        r.position,
        r.started,
        r.ended,
        r.ongoing,
        r.description
      );
    }
  }

  @GetMapping
  @Transactional(
    isolation = org.springframework.transaction.annotation.Isolation.REPEATABLE_READ
  )
  public Object get(Principal p) throws Exception {
    UUID owner = auth.owner(p);
    String body = db.queryForObject(
      "select coalesce((select body||jsonb_build_object('version',version) from profiles where owner=?),'{}')::text",
      String.class,
      owner
    );
    var result = (com.fasterxml.jackson.databind.node.ObjectNode) json.readTree(
      body
    );
    result.set(
      "experience",
      json.valueToTree(
        db.queryForList(
          "select company,position,started::text,ended::text,ongoing,description from employment where owner=? order by ordinal",
          owner
        )
      )
    );
    return result;
  }
}
