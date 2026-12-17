# ADR 003 · Opportunity evidence and tracking

Accepted 2026-12-17 for private evaluation.

Use the existing company as ownership root. A posting describes a vacancy. An optional application stores the user's work. A composite foreign key prevents linking a contact from a different company. Archiving changes workspace visibility only. Closure never deletes an application. Initial save and subsequent stage changes append events through a database trigger. Changes back to earlier stages are corrections and remain visible. Notes are editable without an event. Physical account erasure cascades through history.

Use a version read from the record for full replacements. Check it under row lock or in the conditional conflict update. Independent applications and postings have independent versions. A stale browser must reload. This avoids silent overwrites without locking a record during editing.

Treat public listing contracts separately from authorization to reuse data. Implement a Greenhouse decoder behind JobDiscoveryProvider with only a disabled transport in the application. Maintain one board per company to keep external IDs scoped. For offline snapshots, serialize refresh with the board row and commit state, upserts and missing-posting closure together. Reject ambiguous snapshots wholesale. No jobs returned is ambiguous. Preserve the original posting snapshot and use top-level availability for current state.

Before building any real transport, establish usage rights and a zero-spend contract, reserve a persistent operation ID and shared provider quota before dispatch, and reconcile uncertain outcomes. Require validated outbound DNS and TLS, address restrictions at connect time, no redirects, connect and whole-body deadlines and a deployment egress policy. A transaction around a fixture call is insufficient for network side effects. Revisit application stages only when users need multiple attempts per posting.
