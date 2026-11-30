# MVP Roadmap

This is the historical implementation sequence, not an active commercial roadmap. Phases 1A and 1B merged in PRs #27 and #28. Phase 1C and the pilot are deferred. See [current status](mvp-status.md) and the [maintenance policy](portfolio/maintenance-policy.md).

| Increment | Scope | Gate |
| --- | --- | --- |
| 0.3 | Reconcile independent review and freeze the first workflow. | Approve the decisions and Phase 1A scope. |
| 1A | Dataset boundary and persistence foundation implemented for review. | Separate profiles and mandatory real Community integration tests cover ownership, keys and scoped storage. |
| 1B | Fixed-template validation and atomic publication, retries, revocation and cleanup. Branch: `feature/phase-1b-dataset-import`. | Concurrent idempotency, rollback and deletion tests. Real HTTP limits and measured synthetic import cap. See the [implementation record](reviews/phase-1b-implementation.md). |
| 1C | Typed device lookup, bounded evidence, analyst UI and minimal JSON. | Query plans under skew and synthetic import-to-delete E2E. Demo smoke stays green. |
| Pilot gate | Private deployment, verified secrets and actor provider, recovery and analyst evaluation. | Actual resource and restore results, secure ingress and independent access checks before customer data. |

## Phase 1A | Dataset Boundary and Persistence Foundation

Working branch: `feature/phase-1a-persistence-foundation`.

Startup requires an operator-provisioned datastore role and UUID. Persistence readiness requires the exact Community constraint signatures and online backing indexes. See the [remediation record](reviews/phase-1a-remediation.md) for current evidence and merge gates.

PR title: `feat: phase 1A - dataset persistence foundation`.

Objective: boot the import profile against its own Community instance and prove a minimal owned dataset/version graph write and scoped read through internal test fixtures. Example changed components are `application-demo.yml`, `application-import.yml`, profile registration for legacy controllers/seeder/security, `dataset/access`, `dataset/persistence`, versioned Cypher schema resources, backend Gradle integration test task and CI. Preserve the synthetic preview and existing demo smoke.

Initialize the named Dataset, DatasetVersion and Event uniqueness constraints first. Add SourceNamespace, Account, Identifier and SourceObservation constraints with the first writes to those labels, as specified in ADR 0003. Keep write entry points internal and validate every key component and scope before parameter binding. Use restrictive import security, separate credentials and server-derived identity. The mandatory real database gate checks migration, key uniqueness, missing-key rejection, actor denial, overlapping IDs, wrong-scope edges, and rollback. Verify profile registration and fail-closed configuration independently.

Deliverable acceptance requires the isolated profile to boot, migrations to be rerunnable, the demo to keep its existing behavior and CI to fail if persistence verification is unavailable. No upload-to-database endpoint, new UI, full publication state machine, search, export, deletion API or VPS changes in this PR.

Decisions to close in the PR: exact maintained Community image and driver combination, schema bootstrap mechanism, test identity wiring and enforcement of separate configuration. Community credential capabilities and cross-profile wiring need explicit negative tests. The smallest change is one internal repository transaction creating an owned dataset, version and event with integration tests against the dedicated instance.

## Measurement

The synthetic import capacity harness measured memory, contention, rollback and cleanup within a fixed overlay. See the [migration and capacity evidence](reviews/portfolio-consolidation.md). No imported-data search benchmark or production capacity claim exists. If evidence queries are ever authorized, verify index plans and bounded traversal on skewed fixtures before discussing throughput.
