package career.contacts;

import java.util.Set;
import java.util.UUID;

/** Capability catalog only. No provider endpoint, credential, DTO or network client. */
public final class ContactCapabilities {

  private ContactCapabilities() {}

  public enum Capability {
    PEOPLE_DISCOVERY,
    PUBLIC_PROFILE_ENRICHMENT,
    WORK_EMAIL_ENRICHMENT,
    WORK_EMAIL_VERIFICATION,
  }

  // Only local identifiers cross this boundary. There is no transport or provider DTO.
  public sealed interface Intent
    permits
      PeopleDiscovery,
      PublicProfileEnrichment,
      WorkEmailEnrichment,
      WorkEmailVerification
  {
    UUID owner();
    Capability capability();
  }

  public record PeopleDiscovery(UUID owner, UUID company) implements Intent {
    public Capability capability() {
      return Capability.PEOPLE_DISCOVERY;
    }
  }

  public record PublicProfileEnrichment(
    UUID owner,
    UUID contact
  ) implements Intent {
    public Capability capability() {
      return Capability.PUBLIC_PROFILE_ENRICHMENT;
    }
  }

  public record WorkEmailEnrichment(
    UUID owner,
    UUID contact
  ) implements Intent {
    public Capability capability() {
      return Capability.WORK_EMAIL_ENRICHMENT;
    }
  }

  public record WorkEmailVerification(
    UUID owner,
    UUID contact
  ) implements Intent {
    public Capability capability() {
      return Capability.WORK_EMAIL_VERIFICATION;
    }
  }

  public static Set<Capability> enabled() {
    return Set.of();
  }

  public static void require(Intent intent) {
    if (
      !enabled().contains(intent.capability())
    ) throw new UnsupportedOperationException("Provider execution disabled");
  }
}
