package career.discovery;

import jakarta.validation.constraints.*;
import java.net.URI;
import java.time.LocalDate;
import java.util.Currency;

public record JobOpportunity(
  @NotBlank @Size(max = 200) String title,
  @Size(max = 200) String externalId,
  @Size(max = 1500) String originalUrl,
  @Size(max = 1500) String applicationUrl,
  @Size(max = 200) String location,
  @Pattern(regexp = "REMOTE|HYBRID|ONSITE") String workplace,
  @Size(max = 120) String employment,
  @Size(max = 100) String seniority,
  @Size(max = 12000) String description,
  @Size(max = 1000) String technologies,
  @PositiveOrZero Long minimum,
  @PositiveOrZero Long maximum,
  String currency,
  @PastOrPresent LocalDate published,
  @NotNull Availability availability
) {
  enum Availability {
    UNKNOWN,
    OPEN,
    CLOSED,
  }

  static void link(String url) {
    if (url == null) return;
    URI uri = URI.create(url);
    if (
      !"https".equals(uri.getScheme()) ||
      uri.getHost() == null ||
      uri.getUserInfo() != null ||
      uri.getPort() > 65535
    ) throw new IllegalArgumentException();
  }

  public JobOpportunity {
    link(originalUrl);
    link(applicationUrl);
    if (
      (minimum != null && maximum != null && minimum > maximum) ||
      (minimum != null || maximum != null) != (currency != null)
    ) throw new IllegalArgumentException();
    if (currency != null) Currency.getInstance(currency);
    if (
      externalId != null && externalId.isBlank()
    ) throw new IllegalArgumentException();
  }
}
