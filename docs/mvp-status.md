# MVP Status

Phase 1A adds the separate import profile and Compose stack, named Community constraints and internal owner-scoped dataset/version/event writes and reads. The demo remains the default profile. The synthetic preview remains demo-only and has no database write path. See [testing](testing.md) for the mandatory database gate.

Phase 1B still owns CSV publication, request budgets, deletion and revocation. Customer data remains blocked. Production identity provider, runtime credential privileges, capacity budgets, retention and recovery remain open.

Phase 1A baseline: PR #27 at `8dadf22db75380f59a904f78e72ec5d67fcf7193`. The earlier synthetic preview baseline was `75cfa70`.

| Status | Capability |
| --- | --- |
| Implemented | Financial demo and bearer-protected synthetic CSV preview. Phase 1A adds isolated demo/import profiles and stores, independently provisioned datastore identity, verified Community schema, internal actor/owner-scoped Dataset, DatasetVersion and Event persistence, and deny-all import HTTP. |
| Verified | Independent local follow-up passed backend and Neo4j suites on `ba3022f`. All five hosted checks passed on `8dadf22`, which adds only the historical follow-up report. GitHub confirmed the ruleset is effective on main. See [governance verification](reviews/phase-1a-governance-verification.md). |
| Planned | Phase 1B fixed-template CSV publication, upload budgets, retry idempotency, revocation and deletion. Phase 1C exact search, dated evidence, JSON export and synthetic E2E. See the [roadmap](mvp-roadmap.md). |
| Deferred | Advanced entity resolution, fuzzy matching, fraud scoring, community detection, exposure totals, mapping UI, connectors, GDS, PDF, multi-tenant SaaS, billing and cross-customer matching. |
| Blocked | Real customer intake remains blocked pending verified pilot ingress, secret handling, authorization, resource budgets, audit, retention, deletion and backup restore. The Phase 1A PR remains open for an explicit maintainer merge. |
