# Capability matrix · 2026-12-17

No live API verification. Documented means published by Monid. Mock means tested locally. Unsupported describes the reviewed offering or probe only. Unknown requires evidence. See [source links and gates](sprints/SPRINT_00.md).

| Capability | Evidence | Gap |
|---|---|---|
| Wallet, discovery, inspection | Documented and mock tested | metadata fees and account access unknown |
| Sync execution, async polling | Documented, unsupported in probe | upstream output and reliability unknown |
| People | LinkedIn page advertises title, company, location and keywords, People page adds descriptive search | current-only employer semantics, conjunction, pagination, ranking and duplicates unknown |
| Profile | URL, headline, bio, follower count, employment dates, education and skills advertised | stable IDs, completeness and freshness unknown |
| Work email | discovery and verification indicator advertised | independent verification, confidence, timestamps, catch-all and no-match schema unknown |
| Company lookup and domain resolution | paid enrichment advertised | free search and domain mapping unknown |
| Jobs | paid company openings advertised | free vacancy feed and coverage unknown |
| Quota | daily allowance advertised, local limits mock tested | remaining units, fallback lock and rate ceilings unknown |
| Employment eligibility decisions | unsupported under terms | exclude from product |
| Email sending | unsupported by probe | out of scope |
