# Provider boundaries

Design only. Follow [ADR 001](../engineering/adr/ADR_001_PROVIDER_INDEPENDENCE.md). Implement contracts after sample validation and rights review.

| Boundary | Proposed normalized exchange | Monid disposition |
|---|---|---|
| PeopleDiscoveryProvider | employer, role, region, keywords and opaque continuation → candidate references | advertised candidate |
| ProfileEnrichmentProvider | public reference → dated roles, education and skills | advertised candidate |
| ProfessionalEmailProvider | approved identity → work address and separate verification evidence | discovery candidate, evaluate independent verifier |
| CompanyIntelligenceProvider | company name or domain → canonical entity and domain evidence | seek licensed alternative for free coverage |
| JobDiscoveryProvider | employer, location and role → vacancies with source links and closing dates | evaluate authorized employer feeds |

Keep provider payloads transient. Map through versioned adapters into internal IDs and optional fields. Distinguish absent, withheld and verified values. Attach supplier, upstream source, retrieval time, source observation time if known, mapping version, purpose and expiry per fact. Never infer verification from presence.

In a future PostgreSQL transaction, uniquely reserve a tenant operation ID and worst-case units and cost against workspace, endpoint and user limits. Include pending work, concurrent users and reset windows. Reject unknown prices, unbounded pages or inadequate headroom. Persist dispatch state before sending. Reconcile run IDs and actual charges before releasing reservations. Hold ambiguous timeouts for review. No automatic paid substitutions.

Pin approved routes and schema versions. Bound concurrency and polling per supplier. Open a circuit on repeated failures or drift. Stop on authorization or budget errors. Back off safe reads with jitter within deadline and quota. Preserve other capabilities when one is unavailable.

Coalesce simultaneous identical reads using tenant-scoped keyed hashes of canonical inputs, purpose, route and version. Deduplicate by scoped stable ID or validated canonical URL, never name alone. Use short negative caching and shorter freshness windows for vacancies and email than company metadata, subject to license. Suppress expired or disputed data. Propagate deletion to mappings, derived facts, caches, indexes and upstream processors. Track acknowledgement, prevent reimport and reapply deletions after backup restore.
