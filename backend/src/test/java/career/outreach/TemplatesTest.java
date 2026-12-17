package career.outreach;

import static career.contacts.ContactCapabilities.*;
import static org.junit.jupiter.api.Assertions.*;

import career.contacts.ContactCapabilities;
import java.util.*;
import org.junit.jupiter.api.Test;

class TemplatesTest {

  @Test
  void sixPlainTextTemplates() {
    Map<String, Object> data = Map.of(
      "person",
      "Taylor",
      "employer",
      "Example",
      "sender",
      "Sam",
      "role",
      "CTO",
      "skills",
      "Java",
      "portfolio",
      "https://example.com",
      "opening",
      "Developer"
    );
    Set<String> subjects = new HashSet<>();
    for (var kind : Templates.Kind.values()) {
      var text = Templates.render(kind, data, "An example note");
      assertEquals(text, Templates.render(kind, data, "An example note"));
      assertTrue(
        text.body().contains("Taylor") &&
          text.body().contains("An example note") &&
          text.body().contains("https://example.com")
      );
      assertTrue(subjects.add(text.subject()));
    }
    assertEquals(6, subjects.size());
    assertTrue(
      Templates.render(Templates.Kind.MANAGER, data, null)
        .body()
        .contains("CTO")
    );
    assertTrue(
      Templates.render(Templates.Kind.RECRUITER, data, null)
        .body()
        .contains("Java")
    );
  }

  @Test
  void missingEvidence() {
    Map<String, Object> data = Map.of(
      "person",
      "Taylor",
      "employer",
      "Example"
    );
    assertThrows(IllegalArgumentException.class, () ->
      Templates.render(Templates.Kind.OPPORTUNITY, data, null)
    );
    String text = Templates.render(Templates.Kind.INQUIRY, data, null).body();
    assertFalse(
      text.contains("null") ||
        text.contains("Skills:") ||
        text.contains("https:")
    );
  }

  @Test
  void allContactIntegrationsDisabled() {
    var id = UUID.randomUUID();
    for (Intent intent : List.of(
      new PeopleDiscovery(id, id),
      new PublicProfileEnrichment(id, id),
      new WorkEmailEnrichment(id, id),
      new WorkEmailVerification(id, id)
    ))
      assertThrows(UnsupportedOperationException.class, () ->
        ContactCapabilities.require(intent)
      );
  }
}
