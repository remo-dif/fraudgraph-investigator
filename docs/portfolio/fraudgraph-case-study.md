# FraudGraph Investigator: Engineering Case Study

## Context

Fraud investigations rarely end at a single transaction. An analyst may need to connect several accounts to a shared device, examine how payments form a cycle, and distinguish source evidence from a rule's interpretation. FraudGraph explores that problem with fictional financial records and an isolated synthetic ingestion pipeline. It is not evidence of fraud detection accuracy, commercial adoption, or production readiness.

## Architecture and Decisions

The application uses one Spring Boot artifact and two mutually exclusive execution profiles, not a fleet of services. The React demo consumes REST DTOs; application services coordinate Neo4j repository queries and case mutations. Neo4j was justified by the need to traverse several relationships with different meanings. Ordinary Cypher traversals answer neighborhood questions. A payment event, by contrast, has several participants with roles; projecting that event as a hyperedge preserves the context of their co-occurrence. The visualization represents that hyperedge as an event node. This is an application projection, not a native hypergraph database.

Import runs in its own process and datastore. An operator-provisioned identity marker verifies database role and instance, and a synthetic bearer token resolves to a trusted actor. Persistence keys and queries carry dataset and version scope. A fixed CSV contract and digest receipt tie publication to validated bytes; a successful publication commits an immutable version with source observations and supporting graph relationships. Equivalent retries converge rather than duplicating versions. Revocation establishes the logical access boundary before resumable deletion, with publication and revocation ordered through Neo4j transactions.

## Review and Verification

Phase 1A review drove explicit datastore identity and exact constraint/index verification. Phase 1B review identified upload admission, competing publication/deletion and response handoff as distinct boundaries. The fixes were checked using embedded HTTP and real Neo4j, including both lock orders and recovery after connector flush failure. This does not guarantee revocation of bytes already handed off to the connector or data already copied by a recipient.

PR #29 migrated the same architecture to Spring Boot 4.1.3 and Framework 7.0.11. The exact-candidate review checked image provenance, packaged dependencies, startup against existing synthetic stores and sampled HTTP behavior. Two historical CVE closure recommendations still require explicit maintainer records; the migration merge is not a substitute.

Three capacity runs on candidate `abf070c` reported 24.4–26.0% Neo4j headroom at kernel peak within the 1,536 MiB database and 512 MiB API overlay. No memory limit events, OOM kills or restarts were reported. The first cleanup was comparable to the baseline in the targeted replay. These results apply to the dense synthetic fixture and local limits, not to production workloads.

## Trade-offs and Lessons

Physical isolation adds a database and provisioning step. That is worthwhile for preventing accidental mixing of investigations and uploads, but it is not a multi-tenant authorization model. Immutable evidence improves reproducibility and makes storage, quotas and cleanup first-class concerns. A connector flush is measurable, while client receipt is not proven by the server completing a method. A green smoke check can coexist with a broken analyst route: the dashboard/hypergraph smoke passed while the portfolio browser check found the seeded alert queue unavailable.

[PR #30](https://github.com/remo-dif/fraudgraph-investigator/pull/30) fixed that queue and extended the smoke to check all five seeded investigations and their hypergraph evidence. Current work is maintenance: preserve synthetic-only operation and keep the evidence reproducible. Imported-data search, analyst identity, audited deployment and production capacity remain outside scope.

[Architecture and ADRs](../target-architecture.md) · [Portfolio verification](../reviews/portfolio-consolidation.md) · [Debt register](../technical-debt-report.md)
