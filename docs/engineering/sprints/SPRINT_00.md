# Sprint 00 · Monid feasibility · 2026-12-17

**CONDITIONAL GO for Sprint 01** limited to provider validation and offline work. No production dependency or paid execution. Search and profile coverage warrant investigation. Cost enforcement, lawful reuse, result quality and availability remain unresolved.

## Evidence and spend

Empty Git repository, no commits or staged files at entry. Windows PowerShell, Node 26.13.1, local JBR JDK 21.0.11 outside PATH and cached Gson 2.11.0. Maven, Gradle, Docker and psql absent from PATH. Created .gitignore first. Key presence checked as a boolean only.

**Live verification blocked.** Public documentation and catalog reviewed. Zero authenticated requests authorized or sent, zero runs, $0 incurred by this work. No balance readings, usage observations, contact queries, messages or billing changes. Neither a free metadata guarantee nor an enforceable execution price ceiling was established. A wallet snapshot alone cannot prevent charges.

## Documented HTTP contracts

- [Overview](https://docs.monid.ai/api/overview.html) specifies https://api.monid.ai with Bearer authentication on /v1 routes and JSON POST bodies.
- [POST /v1/discover](https://docs.monid.ai/api/discover.html) accepts a nonempty query and optional limit 1–20. Read count and results containing provider slug, endpoint and price. Search is relevance routed. Never auto-execute the top result.
- [POST /v1/inspect](https://docs.monid.ai/api/inspect.html) takes provider and endpoint. Review inputSchema, price, notes and docUrl. A schema for inputs does not establish output fields.
- [POST /v1/run](https://docs.monid.ai/api/run.html) adds input matching the schema. HTTP 200 can return runId, status, output and providerResponse. HTTP 202 supplies a run ID for later retrieval. No reviewed idempotency key or atomic maximum charge parameter.
- [GET /v1/runs/:runId and GET /v1/runs](https://docs.monid.ai/api/runs.html) cover READY, RUNNING, COMPLETED and FAILED. Page workspace history with limit 1–100 (default 10) and opaque cursor until null. Do not transfer this contract to people results. Check nested providerResponse.httpStatus even on completion. Reconcile actualCost with its stated unit, including microdollars, separately from estimates.
- [GET /v1/wallet/balance](https://docs.monid.ai/api/wallet.html) returns numeric balance.value in USD and balance.currency. No remaining free quota counter established. [Prices](https://docs.monid.ai/guide/pricing.html) can be per call or per result with a base fee. [Terms §5](https://monid.ai/legal/terms) allow price changes at call time.

## Free claims and economics

[LinkedIn](https://monid.ai/lp/free-linkedin-api) advertises /free/linkedin/search and /free/linkedin/enrich, each 30 daily workspace calls resetting at midnight UTC. Ten results per search implies at most 300 rows and only 30 profile reads daily. It describes paid takeover after exhaustion. [People](https://monid.ai/lp/free-people-api) also lists /free/people/search-by-description and /free/people/enrich with 30 daily calls per endpoint. It describes stopping free calls with paid alternatives available. Its 600-person headline does not establish unique or fully enriched contacts.

These are marketing labels. No confirmed production slug/path pairs for these free tools, fallback disable flag, quota error code or numeric burst ceiling. The People page's [free catalog link](https://monid.ai/tools/sft) did not supply the four schemas. Promotional credit still consumes balance. No quota exhaustion test.

The [Ploid catalog](https://monid.ai/tools/ploid) instead lists /search at $0.01 per result, /linkedin/profile at $0.01 per call and /enrich with variable charges. Ten results plus ten profile reads would cost $0.20 before contact lookup at those rates. The LinkedIn page illustrates PDL company enrichment at $0.10 and Clay openings at $0.032 per company. These are examples, not observed costs. No sustainable unit economics without unique match yield, coverage and price stability. See [matrix](../PROVIDER_CAPABILITY_MATRIX.md).

## Failure handling and mock evidence

Overview errors show numeric code and message. Discard message text. Treat 400 as invalid, 401 as bad credentials, 402 as insufficient funds, 403 as workspace denial, 404 as missing, 408 as timeout and 500 as server failure. Nested 404 can mean no match and nested 429 throttling. FAILED can reflect infrastructure failure. Monid describes provider errors as uncharged. Verify against ledger before relying on that claim.

Local policy also stops on HTTP 429, treats 504 as timeout, other 5xx as unavailable and invalid JSON or missing required fields as malformed. Never assume 402 or 429 uniquely identifies free exhaustion. Unknown quota state blocks execution. No availability, latency, retry safety or SLA observations.

Exact successful offline commands from repository root after copying the cached jar to build/gson.jar (see [setup](../../../README.md)). Sandbox compiler cleanup initially failed with AccessDeniedException. A fresh classes directory compiled successfully outside the sandbox.

```powershell
$env:JAVA_HOME="$HOME\.jdks\jbr-21.0.11"
$jar='build/gson.jar'
if ((Get-FileHash $jar).Hash -ne '57928D6E5A6EDEB2ABD3770A8F95BA44DCE45F3B23B7A9DC2B309C581552A78B') { throw 'Unexpected jar' }
& "$env:JAVA_HOME\bin\javac.exe" --release 21 -proc:none -cp $jar -d build/classes probe/Probe.java probe/ProbeTest.java
if ($LASTEXITCODE) { throw 'Compilation failed' }
& "$env:JAVA_HOME\bin\java.exe" -cp "build/classes;$jar" ProbeTest
```

Result `PASS 126 checks (synthetic transport)`. Checks include request construction, gating, budget, balance drift, invalid schemas, HTTP status mapping, simulated timeout and network errors, and log redaction. No socket, TLS, actual timeout timing, nested run parsing or quota enforcement exercised. Client uses 4 s connect and 12 s request timeouts. Fixtures are invented. Live metadata command and prerequisites are in README. Static inspection targets a priced catalog entry without running it. The assumed slug and price shape may fail validation.

## Privacy and rights

[Terms §§3–4](https://monid.ai/legal/terms) permit licensed use in products subject to upstream restrictions and equivalent end-user controls. No standalone resale, spam, unauthorized collection or employment eligibility decisions. Review job-seeker matching and supplier licenses before use. [Privacy §6](https://monid.ai/legal/privacy) describes input and result retention while accounts remain open. Closure alone does not erase history. Request verified deletion through support and track the 30-day window. Ordinary logs persist 14 days and security logs 30. Confirm downstream deletion separately.

## Sprint 01 gates and blocked experiments

1. Obtain explicit free metadata terms, a hard zero-spend control, quota visibility and documented fallback semantics. Confirm upstream permissions and retention. Until then keep live budget zero. Evaluate alternative job feeds, domain sources and independent email verification offline.
2. Once cleared, isolate the workspace and run the four-send metadata check once. Establish actual free pairs via reviewed discovery and inspection in a separately budgeted change. Reject drift, insufficient quota headroom or unclear pricing. Capture sanitized schema summaries and compare wallet before and after each batch.
3. Only after review, propose at most two small search pages combining employer, title, geography and keyword, one founder profile and one explicitly consenting or founder-controlled work-email lookup. No retries or bulk retention. Count current-employer matches, missing fields and duplicate IDs across pages. Compare dated roles, education and skills against the owner's reference. Record only field types, confidence semantics, verification method, age and no-match behavior. Use fixtures for errors. Stop on ambiguous charges or unexpected data. No outbound contact.
4. Reassess cost per unique relevant result and verified address, accuracy and service reliability before adopting any adapter. A tiny sample cannot establish production reliability.
