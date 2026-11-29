# Phase 1B independent follow-up

**REQUEST CHANGES.** The remediation materially improves HTTP admission, lifecycle ordering, error handling, and mandatory coverage. The aggregate resource envelope and reported image vulnerabilities still lack the evidence required for merge.

Reviewed `feature/phase-1b-dataset-import` at `c7b9933c2c012d23fc7630c8114f0158e5f9efe8`. The checkout was clean. The merge base with local `main` remains `0fa8fc4eec990df9190eac063255d999bf1712ee`. This review covers the remediation diff from `53eee2f827a44f3bc739cbbc34c37bf7d33b2605` and preserves the [original review](phase-1b-review.md). No delegated review or new ECC skill execution is claimed for this follow-up.

Java basenames below refer to `backend/src/main/java/com/fraudgraph/investigator/dataset/`. IT refers to `backend/src/test/java/com/fraudgraph/investigator/dataset/DatasetFoundationIntegrationTest.java`.

## Prior finding disposition

| Finding | Disposition | Evidence and limits |
| --- | --- | --- |
| P1B-01 Upload admission | Resolved for the scoped synthetic HTTP profile | `application-import.yml:1–26` disables multipart and form parsing and bounds connector workers/connections. `ImportHttpConfiguration.java:13–22` adds a two-second idle timeout. `DatasetImportController.java:26–109` checks a five-second body budget between blocking reads and lets deletion proceed during body reading. The actual bound includes the final read interval. IT lines 508–570 check 415, 429, deletion during a stalled upload, connection termination and a subsequent 404. Ingress and additional connector limits remain pilot work. |
| P1B-02 Publication and revocation | Database ordering resolved. HTTP evidence remains incomplete | `DatasetImport.java:121–170` acquires a write lock, then reads lifecycle in a separate statement. IT lines 194–278 observe blocked Neo4j transactions in both orders, exercise a failed cleanup commit and preserve a control dataset. The new receipt guard extends to server-side response flush in the single-process profile. See P1B-09. |
| P1B-03 Capacity | Partially resolved, merge-blocking | `DatasetImport.java:20–38` caps datasets and tombstones using a serialized marker lock. IT lines 280–327 exercise skewed 10/50/100-record inputs and ten versions at the largest size. Aggregate peak and cleanup/rollback resource measurements remain open. |
| P1B-04 Transport contract | Resolved for synthetic raw CSV | ADR 0004 and `docs/testing.md:14–24` adopt raw CSV and retain multipart only for demo. The import profile disables both multipart and form parsing, and embedded HTTP exercises unsupported multipart. This does not confer pilot approval. |
| P1B-05 Error handling and audit | Resolved for expected synthetic MVC failures | `ImportErrorHandler.java:11–29` sanitizes media and generic errors. `backend/src/main/java/com/fraudgraph/investigator/exception/GlobalExceptionHandler.java:11–12` confines legacy advice to demo. `ImportReceiptBoundary.java:52–76` records a redacted request ID/status. IT lines 177–190 assert captured log redaction. Connector/security-filter failures outside MVC and production audit semantics remain pilot considerations. |
| P1B-06 Explicit mandatory cases | Resolved in repository CI configuration | `scripts/verify-neo4j-results.py:9–23` requires the four named cases including two explicit Phase 1B cases. Hosted results were unavailable for this SHA. |
| P1B-07 Ambiguous create | Open, nonblocking | Server IDs and global quota bound the consequences. Lost create acknowledgements still lack a reconciliation mechanism. |
| P1B-08 Explicit UNKNOWN provenance | Open, nonblocking | Field-presence semantics are unchanged. Decide the contract and add per-version provenance assertions before using the field as evidence. |

## Remaining merge blockers

### P1B-03 · High — Capacity remains provisional

- **Evidence and conditions.** The benchmark in IT lines 280–327 is useful single-threaded validation/publication evidence. `docs/reviews/phase-1b-implementation.md:45–61` reports used heap sampled after the run, no available Neo4j peak, disk measured across cleanup, and provisional caps. The dataset-root quota and cross-process serialization at `DatasetImport.java:29–38` lack a boundary/concurrency assertion.
- **Impact.** The result does not establish headroom for concurrent HTTP admission or cleanup/rollback near the configured envelope. The expected behavior when competing creates reach the shared quota is untested.
- **Correction and acceptance.** On documented synthetic runtime budgets, capture peak JVM and Neo4j memory, peak allocated data, and rollback/cleanup duration at the near-cap skewed fixture under the intended contention model. Exercise concurrent creation at the quota and check that no extra root is persisted and tombstones continue counting. Publish accepted caps and headroom. Keep pilot capacity separate. [ADR 0004](../adr/0004-import-publication.md)

### P1B-09 · Medium — Receipt boundary lacks a direct race assertion

- **Evidence and conditions.** `DatasetImportController.java:40–77` enters the receipt guard after body reading, and `ImportReceiptBoundary.java:35–61` holds it through synchronous response handling and flush. The HTTP test at IT lines 508–570 proves deletion stays available while a request is still reading its body. It never holds a request after receipt acquisition or shows that deletion returns 429 until the response completes.
- **Impact.** Database race tests prove transaction order. They cannot prove the separate connector handoff guarantee or that an exception during response processing returns the receipt permit.
- **Correction and acceptance.** Add a deterministic embedded HTTP test with a harmless fixture that holds an authorized operation at receipt handoff. Check busy deletion, successful deletion after release, no receipt for a subsequently revoked scope, and permit recovery after a response-processing failure. The approved boundary is handing the response to the local connector for a single process. Client delivery and cross-replica guarantees remain outside it. [ADR 0004](../adr/0004-import-publication.md)

### P1B-10 · High — Reported image findings lack a release disposition

- **Evidence and conditions.** `docs/reviews/phase-1b-implementation.md:59–61` reports 8 Critical and 7 High Java findings plus frontend image matches. `.github/workflows/security.yml` runs a source scan with informational exit behavior. A prior zero-match npm lockfile scan did not cover packaged Java dependencies or the frontend runtime image.
- **Impact.** There is no recorded advisory-by-advisory package/runtime applicability or remediation decision for the images. Scanner severity alone does not establish reachability or a demonstrated compromise.
- **Correction and acceptance.** Attach exact-SHA image digests and machine-readable scans. For each High/Critical result, identify the resolved component, fixed version or mitigation, relevance to the enabled runtime, and disposition. Update affected direct or managed dependencies/base images, or obtain an explicit scoped exception with evidence. Re-scan and obtain the exact-SHA hosted checks before merge.

## Independent verification

- `git status --short --branch`, `git rev-parse HEAD`, `git merge-base HEAD main`, and `git diff --check 53eee2f..HEAD` established baseline and clean diff. Inspected the updated source, tests, ADR, and remediation record.
- Both Compose configurations passed `config --quiet` with a synthetic import password. The GitHub connector returned no check runs for the exact SHA. Authenticated `gh pr list --head feature/phase-1b-dataset-import --state all` returned no PR. `gh api repos/remo-dif/fraudgraph-investigator/rules/branches/main` confirmed all five effective required contexts (backend, frontend, Neo4j, Compose smoke and Trivy).
- Ran `gradle :backend:clean :backend:test :backend:neo4jIntegrationTest --no-daemon --no-build-cache --rerun-tasks` and `python3 scripts/verify-neo4j-results.py` on a read-only checkout copied to a temporary build directory in the Gradle 8.14.3/JDK 21 container, with Testcontainers on Docker Desktop. Exit 0 in 2m 38s. XML recorded 13 fast tests and 4 mandatory integration cases, all passing and none skipped.
- The independent run reproduced the capacity fixture. Validation and publication took 408 ms for 10 rows, 540 ms for 50 rows, and 2,182 ms total for ten 100-row versions at 63,542 bytes per upload. The largest graph had 14,055 nodes and 19,010 relationships. The disk allocation sample rose from 528,428 to 529,644 KiB across the fixture. Runner heap used afterward was 67,118,784 bytes, and Neo4j peak was unavailable. This corroborates the small single-run fixture and leaves the aggregate peak gate open.
- Both isolated Compose startup checks passed. Used UUID-named projects, started the database with `up -d --wait`, provisioned the marker through `cypher-shell`, and rebuilt the API with `up -d --build`. `python scripts/demo-smoke.py http://127.0.0.1:18080` verified eight nodes and two hyperedges. The import API returned 403 for dataset creation with the token unset. Project-scoped `down` stopped both stacks and retained their synthetic volumes.
- Re-ran Trivy 0.71.1 using `image --image-src docker --scanners vuln --severity HIGH,CRITICAL --timeout 420s --no-progress --format table` on the existing development images. Their local IDs were `sha256:da1d05e1ee7f869f1ae8b2824e02ccf26a51991ec2861f9051bce8e3d2f2d923` (backend) and `sha256:0a486fda66bc7778494ec53c2707070dd9481d214b68959a87849b53681b3be5` (frontend). The image metadata had no source SHA label. The backend scan reproduced 15 bundled Java findings (8 Critical, 7 High) and zero matching Ubuntu package findings. Examples include Jackson core/databind 2.21.4 and Netty 4.1.135.Final. The frontend scan also emitted Go runtime/library matches. Tool output was truncated and does not supply a complete advisory inventory. Scan execution succeeded. Runtime reachability and the exact-SHA release image disposition remain unverified.

No application code, GitHub settings, or deployed resources were modified. No commit, push, merge, or Phase 1C work was performed. Real customer-data intake remains outside the approved scope.

**REQUEST CHANGES**
