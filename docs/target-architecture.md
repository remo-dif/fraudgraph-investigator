# Architecture | Current Boundaries and Deferred Design

One Spring Boot modular monolith serves one profile per process. React calls the demo REST API; controllers use DTOs and delegate to services and Neo4j repositories. Import uses a separate runtime instance of the same artifact with its own Neo4j and no analyst frontend. Profile registration, credentials and a role/UUID identity marker prevent accidental routing; the marker is not protection against a database administrator.

```mermaid
flowchart LR
  UI[React analyst UI] --> Demo[Demo controllers and services]
  Demo --> DemoDB[(Seeded demo Neo4j)]
  Client[Local synthetic CSV client] --> Gate[Import authentication and request budget]
  Gate --> Lifecycle[Validation and lifecycle service]
  Lifecycle --> ImportDB[(Separate import Neo4j)]
```

The demo projects payment events as typed hyperedges over ordinary Neo4j relationships. Import stores source observations separately from domain events. It binds validation to bytes and contract digests, commits each scoped version atomically and uses owner checks and lifecycle ordering to prevent publication after revocation. Cleanup can be retried after the logical access boundary closes. Physical separation costs an additional database, but makes a profile wiring error harder to turn into accidental disclosure.

## Decisions

- [ADR 0002](adr/0002-dataset-isolation.md) sets the physical boundary, profiles, authorization and cache scope.
- [ADR 0003](adr/0003-versioned-evidence.md) defines scoped identity, constraints and provenance.
- [ADR 0004](adr/0004-import-publication.md) defines atomic import, retries and deletion.
- [ADR 0005](adr/0005-bounded-evidence-queries.md) defines the first investigative reads and budgets.

The fixed CSV contract and scoped version lifecycle are implemented. Typed identifier search, dated evidence and an allowlisted JSON export are deferred Phase 1C design. Already downloaded copies would be outside revocation.

Import uses bounded raw CSV, not multipart. The separate demo preview accepts multipart, is bearer-protected and does not persist data. See the [threat model](threat-model.md) for production controls that are not implemented.

See [current status](mvp-status.md) and the [engineering case study](portfolio/fraudgraph-case-study.md) for evidence and trade-offs.
