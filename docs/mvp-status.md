# Project Status

FraudGraph is maintained as a synthetic engineering portfolio. The status below reflects `main` at `589a09d405e8e7ae327331d44f3b4925f2a4da41`.

| Milestone | State and evidence |
| --- | --- |
| Financial demo | Implemented: dashboard, alerts, investigations, graph, hypergraph, search and case operations against seeded Neo4j. See the [portfolio verification](reviews/portfolio-consolidation.md) for exercised routes and exceptions. |
| Phase 0.3 | [PR #26](https://github.com/remo-dif/fraudgraph-investigator/pull/26) merged. Its decisions remain part of the engineering record. |
| Phase 1A | [PR #27](https://github.com/remo-dif/fraudgraph-investigator/pull/27) merged at `0fa8fc4`: separate stores, datastore identity, exact schema and scoped persistence. [Governance evidence](reviews/phase-1a-governance-verification.md). |
| Phase 1B | [PR #28](https://github.com/remo-dif/fraudgraph-investigator/pull/28) merged at `4b873ed`: synthetic CSV validation, atomic publication, immutable versions, provenance, retries, revocation and cleanup. [Implementation record](reviews/phase-1b-implementation.md). |
| Spring Boot migration | [PR #29](https://github.com/remo-dif/fraudgraph-investigator/pull/29) merged at `b0abd13`; candidate `abf070c` packaged Framework 7.0.11. The [migration report](reviews/spring-boot-4-migration.md) preserves its original working-tree evidence. Formal closure of the two historical MVC findings was not located. |
| Demo reliability | [PR #30](https://github.com/remo-dif/fraudgraph-investigator/pull/30) merged at `589a09d`: restored the seeded alert queue and its hypergraph evidence, sanitized demo request errors, and preserved the frontend port through the proxy. |
| Phase 1C | Deferred and unauthorized: imported-data entity search, analyst UI, evidence traversal and JSON export. Demo graph and search are not connected to import. |
| Customer data and pilot | Not authorized. Production identity, audit, least-privilege credentials, retention, restore, deployment and capacity validation are not demonstrated. |
