# Repository instructions

- Keep the application a modular monolith. Isolate vendor schemas and credentials inside adapters. Record significant decisions in docs/engineering/adr.
- Persist operation identity and reserve shared quota atomically before external effects. Reconcile ambiguous outcomes before replay. Keep provider selection deterministic.
- Default to offline synthetic tests. Follow README verification after probe changes. Separate observations, vendor claims and unknowns with dated evidence and exact commands.
- Require explicit scope, confirmed pricing, hard spend limits and data rights before live work. Never silently switch providers or tiers. Sprint 00 allows zero spend and no outreach.
- Use environment secrets. Never print credentials, contacts, request bodies or raw errors. Keep captures outside the repository. Review ignore rules when adding paths, never force-add sensitive files. Inspect working and staged content for secrets and personal data before commits. Never push without authorization.
