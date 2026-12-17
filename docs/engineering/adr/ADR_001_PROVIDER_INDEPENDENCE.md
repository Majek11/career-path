# ADR 001 · Provider independence

Accepted 2026-12-17 for design. Implementation deferred.

Monid routes to multiple vendors with different terms, output shapes and costs. Binding workflows to its catalog would couple product behavior to mutable rankings and pricing.

Adopt [capability boundaries](../../architecture/PROVIDER_ARCHITECTURE.md) inside one application. Pin reviewed routes by capability. Keep vendor identifiers scoped and translate responses at the boundary. Reject unsupported requests explicitly.

This adds mapping and contract tests per adapter but permits replacing a single supplier without migrating every workflow. A generic remote execution proxy would expose billing choices to callers. Separate services add coordination overhead before scale warrants it. Revisit after measured volume or isolation requirements change.
