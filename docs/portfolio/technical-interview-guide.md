# Technical Interview Guide

## 30 Seconds

FraudGraph is a synthetic financial investigation workspace. It uses Neo4j to follow accounts, payments and devices, and projects payment events as hyperedges to preserve participant roles. A separate Spring Boot profile demonstrates validated CSV imports, atomic publication and scoped deletion without connecting uploaded data to the demo.

## Two Minutes

Show the dashboard, then open **Circular transfer loop** from Alerts. Compare the account neighborhood with a payment event's participant view. Explain why the second view is a projection rather than a new database. Then explain why the ingestion API runs separately, how immutable versions anchor source observations, and how concurrent delete and publish were tested against Neo4j. End with scope: synthetic data, no imported search, and no production assurance.

## Five Minutes

1. **0:00–1:00:** Walk through React, REST DTOs, services and repositories.
2. **1:00–2:00:** Compare the pairwise data model with the event-centric projection.
3. **2:00–3:00:** Explain independent credentials, role/UUID markers and actor scope.
4. **3:00–4:00:** Explain validation digests, transaction commit and revocation ordering.
5. **4:00–5:00:** Show the XML gate, capacity limits, migration evidence and known gaps.

## Ten Questions

| Question | Evidence-based answer |
| --- | --- |
| Why Neo4j? | The investigation crosses account, event, device and merchant paths; relationship semantics are central. SQL would be simpler for tabular search and standard reports. |
| Is this a native hypergraph? | No. The application projects event nodes and typed participant roles over ordinary stored relationships. |
| Why one artifact? | Shared build and contracts, separate profile-specific controllers and datastores, no service-to-service coordination. |
| What prevents wrong routing? | Separate credentials and a fail-closed role/UUID marker; not protection against a privileged database administrator. |
| How is evidence reproduced? | Immutable dataset version, source namespace and observation identity, with validated content bound by digest. |
| What makes retries safe? | Equivalent content and scope converge to the same publication rather than duplicating graph writes. |
| Can deletion race with import? | Yes. The integration gate verifies both orderings and rollback; revocation prevents later publication. |
| Does a flushed receipt prove delivery? | No. It proves only the local connector handoff boundary tested by the application. |
| How is capacity bounded? | A fixed synthetic workload was run under explicit container budgets with cgroup peaks, limit counters and cleanup timings. |
| What did the Boot migration prove? | Both profiles and sampled contracts survived a coordinated dependency upgrade; fixed Framework modules were packaged and inspected. This is not blanket compatibility. |

## Five Trade-offs

- Neo4j traversal flexibility versus the operational simplicity of SQL.
- Hypergraph projection versus a native storage engine and additional integration effort.
- Physical store isolation versus local provisioning overhead.
- Immutable evidence and retries versus quota and cleanup complexity.
- Synthetic bearer gating versus production-grade actor identity and audit.

## Review Examples

1. [Phase 1A review](../reviews/phase-1a-review.md): routing and schema assumptions led to explicit identity and exact schema checks.
2. [Phase 1B review](../reviews/phase-1b-review.md): upload admission and competing lifecycle transitions needed tests on real infrastructure.
3. [Phase 1B follow-up](../reviews/phase-1b-follow-up.md): receipt handoff needed direct checks for clean flush and exception recovery.
