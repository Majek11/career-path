package career.outreach;

import java.util.*;
import java.util.stream.Collectors;

final class Templates {

  enum Kind {
    MANAGER,
    RECRUITER,
    OPPORTUNITY,
    INQUIRY,
    NO_RESPONSE,
    CONVERSATION,
  }

  record Message(String subject, String body) {}

  static String lines(String... values) {
    return Arrays.stream(values)
      .filter(Objects::nonNull)
      .map(String::strip)
      .filter(s -> !s.isEmpty())
      .collect(Collectors.joining("\n"));
  }

  static Message render(Kind kind, Map<String, Object> t, String context) {
    String company = (String) t.get("employer"),
      job = (String) t.get("opening");
    if (
      kind == Kind.OPPORTUNITY && job == null
    ) throw new IllegalArgumentException();
    String subject = switch (kind) {
      case MANAGER -> "Engineering at " + company;
      case RECRUITER -> "Career opportunities at " + company;
      case OPPORTUNITY -> job + " at " + company;
      case INQUIRY -> "A question about " + company;
      case NO_RESPONSE -> "Following up on my note";
      case CONVERSATION -> "Following up on our conversation";
    };
    String role = (String) t.get("role");
    String perspective =
      role == null || role.equals("OTHER")
        ? ""
        : "From your perspective as " +
          (role.equals("CTO")
            ? "CTO"
            : role.replace('_', ' ').toLowerCase(Locale.ROOT)) +
          " at " +
          company +
          ", ";
    String question = switch (kind) {
      case MANAGER -> perspective.isEmpty()
        ? "What does your engineering team look for in new colleagues?"
        : perspective +
          "what does your engineering team look for in new colleagues?";
      case RECRUITER -> "Could you point me toward roles that might fit my background?";
      case OPPORTUNITY -> "I’m interested in the " +
        job +
        " position at " +
        company +
        ". Is there anything you recommend I highlight in my application?";
      case INQUIRY -> "I’m interested in " +
        company +
        ". Where would you recommend I look for future opportunities?";
      case NO_RESPONSE -> "I wanted to follow up on my earlier message. Would you have time to share any guidance?";
      case CONVERSATION -> "Thank you for our conversation. What would you suggest as a next step?";
    };
    String skills = (String) t.get("skills");
    String bio =
      kind == Kind.NO_RESPONSE || kind == Kind.CONVERSATION
        ? ""
        : lines(
            (String) t.get("headline"),
            skills == null || skills.isBlank() ? null : "Skills: " + skills
          );
    String signature = lines(
      (String) t.get("sender"),
      (String) t.get("portfolio"),
      (String) t.get("github"),
      (String) t.get("profile")
    );
    subject = subject.replaceAll("[\\r\\n]+", " ");
    String introduction = lines(bio, context);
    return new Message(
      subject.substring(0, Math.min(200, subject.length())),
      String.join(
        "\n\n",
        "Hello " + t.get("person") + ",",
        lines(introduction, question),
        signature.isEmpty() ? "Thank you." : lines("Best,", signature)
      )
    );
  }
}
