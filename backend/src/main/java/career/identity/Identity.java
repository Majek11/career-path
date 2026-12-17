package career.identity;

import static java.nio.charset.StandardCharsets.UTF_8;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.security.*;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.userdetails.*;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@Service
@RestController
@RequestMapping("/api")
public class Identity implements UserDetailsService {

  final JdbcClient db;
  final PasswordEncoder encoder;

  public Identity(JdbcClient db, PasswordEncoder encoder) {
    this.db = db;
    this.encoder = encoder;
  }

  public UserDetails loadUserByUsername(String email) {
    return db
      .sql("select * from accounts where email=?")
      .param(email.strip().toLowerCase(Locale.ROOT))
      .query((r, i) ->
        User.withUsername(r.getString("id"))
          .password(r.getString("password_hash"))
          .roles("USER")
          .disabled(!r.getBoolean("active"))
          .build()
      )
      .optional()
      .orElseThrow(() -> new UsernameNotFoundException("Invalid login"));
  }

  public UUID owner(Principal p) {
    return db
      .sql("select id from accounts where id=?::uuid and active")
      .param(p.getName())
      .query(UUID.class)
      .optional()
      .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
  }

  record Signup(
    @NotBlank @Email @Size(max = 254) String email,
    @NotBlank @Size(min = 12, max = 128) String password,
    @NotNull @Pattern(regexp = "[a-f0-9]{64}") String token
  ) {}

  @PostMapping("/accept")
  @Transactional
  public void accept(
    @Valid @RequestBody Signup signup
  ) throws NoSuchAlgorithmException {
    String email = signup.email.toLowerCase(Locale.ROOT);
    String digest = HexFormat.of().formatHex(
      MessageDigest.getInstance("SHA-256").digest(signup.token.getBytes(UTF_8))
    );
    String hash = encoder.encode(signup.password);
    int used = db
      .sql(
        "update invitations set used=now() where digest=? and email=? and revoked is null and used is null and expires>clock_timestamp()"
      )
      .params(digest, email)
      .update();
    if (
      used != 1 ||
      db
        .sql(
          "insert into accounts(email,password_hash) values (?,?) on conflict do nothing"
        )
        .params(email, hash)
        .update() != 1
    ) throw new IllegalArgumentException();
  }

  @GetMapping("/me")
  Map<String, String> me(Principal p) {
    return Map.of(
      "email",
      db
        .sql("select email from accounts where id=?")
        .param(owner(p))
        .query(String.class)
        .single()
    );
  }

  @GetMapping("/csrf")
  Map<String, String> csrf(
    org.springframework.security.web.csrf.CsrfToken token
  ) {
    return Map.of("token", token.getToken());
  }
}
