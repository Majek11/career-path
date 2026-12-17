package career.discovery;

import java.util.List;

public interface JobDiscoveryProvider {
  List<JobOpportunity> snapshot(String board);

  enum Reason {
    DISABLED,
    INCOMPLETE,
    MALFORMED,
    OVERSIZE,
    REDIRECT,
    TIMEOUT,
    UNAVAILABLE,
    RATE_LIMITED,
  }

  class Failure extends RuntimeException {

    final Reason reason;

    Failure(Reason reason) {
      super(reason.name());
      this.reason = reason;
    }
  }
}
