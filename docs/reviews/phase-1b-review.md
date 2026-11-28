# Phase 1B independent architecture, security and code review

Reviewed `feature/phase-1b-dataset-import` at `53eee2f827a44f3bc739cbbc34c37bf7d33b2605` against its merge base with local `main`, PR #27 merge `0fa8fc4eec990df9190eac063255d999bf1712ee`. The working tree was clean before review. Scope includes the 19-file implementation diff, repository instructions, approved ADRs 0002–0005, canonical design/testing/contract/status documents, Phase 1A reviews and governance record, and the Phase 1B implementation claims. This is approval review for synthetic development only.

## Executive summary

The monolith, dedicated Neo4j deployment, event-centric schema and atomic database transaction are appropriate for the thin slice. The implementation separates dataset creation from owner-scoped version publication, binds import attempt keys to scope and exact bytes, and uses a shared lifecycle write lock for publication and deletion. The existing real database tests exercise duplicate publication, immutable version creation and rollback. No Critical finding or demonstrated authorization breach was established. The important blockers are the request resource boundary, unverified publication/revocation interleavings, absence of measured capacity, and insufficiently explicit transport and CI acceptance gates.

Spring Boot 3.5.16, Java 21, Gradle 8.14.3, Commons CSV 1.14.1, springdoc 2.10.1 and Boot-managed Neo4j driver/Testcontainers dependencies are used. Demo and import run Neo4j Community 5.24 and 5.26 respectively. Installed ECC Spring Boot security, security-review, Spring Boot TDD/verification, Java standards and Docker guidance informed the review. All nine requested skill directories were found. The installed ECC security-reviewer, java-reviewer, architect, code-reviewer and tdd-guide roles contributed focused static reviews. Runtime tests below were run by the lead reviewer.

Production Java references use file basenames in `backend/src/main/java/com/fraudgraph/investigator/dataset/` unless qualified. `IT` denotes `backend/src/test/java/com/fraudgraph/investigator/dataset/DatasetFoundationIntegrationTest.java`. Findings distinguish source evidence from untested behavior.

## Findings

### P1B-01 · High · Merge-blocking — Request body work can bypass or monopolize admission

- **Evidence and conditions.** `DatasetImportController.java:24,35–80` acquires the sole permit before synchronously reading a bounded CSV body, with no total body deadline. Create and revocation share that permit. `application-import.yml:1–19` disables multipart but leaves Spring Boot's default form filter enabled. That filter is ordered before security and parses applicable request bodies independently of this controller cap. This is a static framework/configuration finding. No resource-abuse request was executed. [Boot 3.5 auto-configuration](https://docs.spring.io/spring-boot/3.5/api/java/org/springframework/boot/autoconfigure/web/servlet/WebMvcAutoConfiguration.html) · [Spring Framework 6.2 filters](https://docs.spring.io/spring-framework/reference/6.2/web/webmvc/filters.html)
- **Impact.** A slow admitted upload can hold the permit and delay legitimate deletion or validation. Form-body processing may consume resources before authorization and admission even with multipart disabled. The ten-second transaction deadline starts after reading and parsing.
- **Correction and acceptance.** Disable unused form body parsing in import. Enforce an explicit overall request-body deadline and bounded ingress/connection work. Keep deletion available or specify a measured upper bound on its admission delay. Prove at the real HTTP boundary that unauthorized and unsupported bodies do not reach parsers, over-limit input fails, and admission is recovered after timeout, rejection or disconnect. Check concurrent 429 behavior and absence of partial writes using bounded synthetic fixtures. Relevant requirements are the threat model, target upload boundaries and testing Phase 1B.

### P1B-02 · High · Merge-blocking — Publication/revocation ordering remains materially unverified

- **Evidence and conditions.** `DatasetImport.java:58–108,110–154` has a shared Neo4j write lock and two deletion transactions. IT lines 177–212 manually set DELETING, then verify retry cleanup. Lines 229–243 race equivalent publications. Neither test overlaps publication with real deletion or interrupts the actual cleanup transaction. `DatasetImportController.java:70–80,105–107` releases admission before the response is serialized.
- **Impact.** The tests cannot establish both lock orderings, absence of late publication, or ADR 0004's in-flight response guarantee. A response prepared before revocation can still be in flight. No post-revocation write or resurrection was observed.
- **Correction and acceptance.** Add coordinated real Neo4j tests for both lock winners and deterministic cleanup failure between the two commits. Assert publication cannot succeed after committed revocation, cleanup resumes through the actual delete method, only the tombstone remains, and another dataset and its links remain intact. Define and verify the safe response-completion boundary for the existing validation/version receipts. Search and export response coordination belong to Phase 1C. Relevant requirement is ADR 0004 and the roadmap deletion gate.

### P1B-03 · High · Merge-blocking — The supported import cap has no capacity evidence

- **Evidence and conditions.** `CanonicalDataset.java:13–16` caps at 64 KiB and 100 data rows, `DatasetImport.java:70–77` limits to ten versions per dataset and `DatasetImportController.java:24` admits one operation. `DatasetImport.java:28–37,110–132` has no total dataset/root or tombstone bound. The implementation record lines 13–19 and 35 calls these provisional and lists measurement as outstanding.
- **Impact.** Single-request limits constrain parser allocation but do not establish sufficient heap, elapsed-time or datastore capacity. Sequential authenticated activity can accumulate roots indefinitely even when concurrency is one. The multi-label cleanup match at `DatasetImport.java:120–125` also warrants checking the actual plan as unrelated datasets grow.
- **Correction and acceptance.** Measure representative bounded synthetic cases up to the configured byte/row/version caps, with skewed identifiers and high observation density. Record host/container/JVM settings, fixture seed, rows/sec, peak memory and temp usage, DB growth, rollback latency and contention. Choose and document the supported synthetic cap and dataset/tombstone budget or lifecycle policy. Do not extrapolate to pilot capacity. Relevant requirements are ADR 0004, MVP measurement and the Phase 1B gate.

### P1B-04 · Medium · Merge-blocking — Raw CSV transport is a reasonable deviation with an open acceptance gate

- **Evidence and conditions.** `application-import.yml:1–4` disables multipart. `DatasetImportController.java:35–50` accepts raw CSV only, while `docs/testing.md:23` requires multipart limits and cleanup. IT lines 272–316 cover selected real HTTP cases, but not unsupported media, chunked/boundary cases, concurrency or interrupted requests.
- **Impact.** The current HTTP suite can pass without enforcing the intended transport contract under rejection and interruption. The historical demo should keep multipart independently.
- **Correction and acceptance.** Explicitly adopt raw CSV for 1B in architecture and testing docs if approved, replacing irrelevant multipart spool/part limits with raw body checks and proof that multipart is rejected without spooling. Add named embedded HTTP tests for media, size, chunking, abort, authorization and admission. Relevant requirements are the target upload boundary and testing Phase 1B.

### P1B-05 · Medium · Merge-blocking — Unexpected import errors and failure audit are not consistently sanitized

- **Evidence and conditions.** `DatasetImportController.java:84–107` handles normal application errors and supplies no-store. MVC exceptions raised before handler resolution may instead reach `backend/src/main/java/com/fraudgraph/investigator/exception/GlobalExceptionHandler.java:48–55`, which returns the raw exception message with HTTP 500. Boot's `include-message: never` does not govern that custom advice. `DatasetImport.java:157–162` converts Neo4j errors to a generic exception but records no separate safe failure audit. Existing sentinel tests assert response bodies for normal validation only.
- **Impact.** Unsupported media and unexpected paths can have incorrect response status or disclose internals. Failed transactions have no safe operational evidence, contrary to ADR 0004. No runtime credential or confidential data leak was observed.
- **Correction and acceptance.** Apply import-scoped advice for framework-level expected errors and generic failures, with stable status/code and no-store. Emit one bounded, redacted terminal event per failed operation outside the transaction with opaque scope/correlation and a coarse reason. Verify negative media and generic-error responses and logs against synthetic sentinel values, including driver failures.

### P1B-06 · Medium · Merge-blocking — Mandatory XML validation does not require Phase 1B cases by name

- **Evidence and conditions.** `.github/workflows/ci.yml:64–85` forces fresh execution, verifies XML and uploads artifacts. `scripts/verify-neo4j-results.py:6–21` requires two historical Phase 1A names. Phase 1B functions are helper calls within the existing IT method at lines 158–163.
- **Impact.** A regression dropping the Phase 1B helper calls can pass the required verifier. This is independent of hosted ruleset enforcement.
- **Correction and acceptance.** Promote publication/idempotency, rollback/deletion race, and HTTP resource/auth checks to explicit named integration cases. Require those cases in the fresh-report verifier and prove it fails on omitted, skipped or failed cases. Relevant requirements are testing Phase 1B and the required Neo4j gate.

### P1B-07 · Medium · Nonblocking for this synthetic increment — Dataset creation has an ambiguous-outcome gap

- **Evidence and conditions.** `DatasetImport.java:28–37,157–162` creates a random ID in a managed write. A client retry after an unknown create outcome invokes the method again and receives a different ID. Publication's attempt key does not cover dataset creation.
- **Impact.** A lost creation response can leave an owner-bound empty dataset that the client cannot recover by retry. This does not undermine version idempotency or allow resurrection of a deleted ID.
- **Correction and acceptance.** Decide whether creation needs an owner-scoped request key or an explicit empty-dataset reconciliation policy. Verify acknowledgement-loss recovery or documented quota/cleanup, and preserve server-generated IDs. Relevant requirements are ADRs 0002/0004 and bounded lifecycle.

### P1B-08 · Low · Nonblocking — Explicit UNKNOWN status loses field-presence provenance

- **Evidence and conditions.** `CsvPreviewValidator.java:162–167` defaults absent status to UNKNOWN. `DatasetImport.java:184–199` skips observations for UNKNOWN regardless of whether it was supplied. IT lines 249–258 test aggregate event counts and distinct device record numbers, not exact per-version field, namespace, timestamp and digest tuples.
- **Impact.** The graph cannot distinguish an explicit source assertion from the system default for that field. Aggregate assertions can miss incorrect evidence assignment to an older or corrected version.
- **Correction and acceptance.** Preserve field presence separately or document explicit equivalence under the contract. Assert exact per-version identifier, row, timestamp, digest and scope tuples for original/corrected versions and duplicate rows. Relevant requirement is ADR 0003.

## Phase 1A regression, authorization and persistence

- Profile exclusivity, independently provisioned datastore marker, separate Compose stores and import repository exclusions remain. Existing integration assertions still test reversed pairings, absent/wrong marker, exact signatures and online backing indexes, no legacy seeder or CaseRepository, and an import request to the old preview route denied. The new schema additions use the same exact-signature check. The legacy frontend and seed model are unchanged.
- Import routes are method/path-allowlisted and deny other requests. An unset or short token grants no authority. Matching a configured synthetic Bearer token assigns one fixed server-side identity, regardless of request identity headers. This is a single shared development operator, not multi-user isolation over HTTP. The backend has no trusted issuer/subject provider. Publish and delete verify the owner under the lifecycle lock, and validation checks the owner before and after parsing. Absent/foreign/inactive scope maps to the same unavailable response in the ordinary service paths. No digest grants access. Wrong-owner HTTP parity and full deny matrix need stronger tests. P1A-04 is addressed for the restricted synthetic path only.
- Validation and publication share the same fixed-parser semantics and byte snapshot. Existing parser checks cover UTF-8 decoding, BOM stripping, duplicate headers, RFC CSV quoting, column/field bounds, logical record numbers, UTC conversion and exact minor-unit arithmetic. Identifiers preserve case/leading zeros under existing trimming. Equal normalized event duplicates retain separate row provenance. Conflicts fail before writes. The aggregate Phase 1B HTTP suite does not prove every parser corner case, notably fixed-template quoted multiline, line ending/digest parity and explicit optional presence.
- Parameterized publication binds the five-part attempt key (dataset, namespace, exact bytes digest, mapping digest and contract). Authorization precedes attempt lookup. Version UUID is chosen once before managed retry. Attempt, version, graph and PUBLISHED state share one transaction. The retry window is two seconds, and individual Neo4j transactions have a ten-second configured deadline. Neither is a total HTTP deadline. Tests exercise coordinated equivalent service publications and an actual uniqueness-triggered rollback. Network acknowledgment loss, different simultaneous imports and publication/deletion ordering are unverified.
- Dataset-scoped namespaces, accounts and typed identifiers are reused across versions. Event and observation identities include version. Edges carry dataset/version and event-specific provenance; shared identifiers connect observations without merging accounts. This supports Phase 1C's typed device lookup without generalized resolution infrastructure. Phase 1C still needs bounded query design verification as specified in ADR 0005.
- Revocation commits DELETING first, then deletes known graph labels for that dataset and commits an owner-bound tombstone. Repeated delete can resume, and publish requires ACTIVE under the lock. Logical deletion does not imply immediate erasure of downloaded copies, database logs, media, or backups.

## Acceptance coverage matrix

| Area | Implemented assertion or source evidence | Remaining acceptance gap |
| --- | --- | --- |
| Datastore isolation | Two real instances, reversed configuration rejection, marker/constraints and legacy repository tests retained | Pilot network/credential isolation and privilege split |
| Authentication | Missing token denied on create, configured token assigns fixed actor, spoofed actor header ignored | Wrong/short token, all-route denial matrix, pilot issuer/subject |
| Authorization | Owner under transaction lock, wrong owner service deletion, prior scoped read checks | HTTP parity and permission-negative cases, no multi-actor HTTP claim |
| CSV validation | Shared parser, invalid timestamps, equal duplicates, digest mismatch | Fixed-template quoted/multiline, Unicode and boundary matrix |
| Provenance | Device observation record numbers and event count | Exact corrected/original tuples and explicit UNKNOWN |
| Graph identities | Eight verified signatures/indexes at startup, direct checks of original keys | Independent duplicate tests for every new key |
| Import atomicity | Real constraint failure leaves one root, no graph/edges | Failure audit, interrupted/ambiguous operation verification |
| Concurrent idempotency | Two bounded concurrent service calls converge to same version | Exact attempt count and actual distinct-key/ack-loss cases |
| Immutable versioning | Correction gets new version, two events persist | Original and corrected graph field assertions |
| Rollback | Actual rollback after writes begin, successful retry | Measured rollback duration under cap/skew |
| Deletion/revocation | Repeat, simulated DELETING state, no graph/edges after retry | Real lock race, failed cleanup, other graph and in-flight responses |
| Resurrection prevention | Re-publication denied after deletion | Both coordinated lock orders and pilot restore/tombstones |
| HTTP transport | Embedded raw-CSV happy path, unauthorized create, 413 and 422 | Formal transport decision and negative real-boundary cases |
| Resource budgets | Provisional cap, one permit, no multipart spool | Pre-auth parser, body deadline, active/cumulative budget and measurement |
| Error redaction | Normal validation response sentinel omitted, generic DB error | Unsupported/generic HTTP paths, log sentinel and terminal audit |
| Demo preservation | Separate demo starter, unchanged application UI and seed-aware smoke workflow | No new browser E2E expected in 1B |
| Mandatory CI | Clean execution, historical named report verifier, artifacts and downstream smoke | Require named 1B cases and exact-head hosted run evidence |

## Independent verification

- `git status --short --branch`, `git rev-parse HEAD`, `git merge-base HEAD main`, `git diff 0fa8fc4..HEAD` and `git diff --check 0fa8fc4..HEAD` established baseline and diff. No whitespace findings.
- Docker Desktop engine 29.8.1 was available with approval. Ran `gradle :backend:clean :backend:test :backend:neo4jIntegrationTest --no-daemon --no-build-cache --rerun-tasks` in `gradle:8.14.3-jdk21`, with a read-only checkout, temporary build copy, Docker socket and `TESTCONTAINERS_HOST_OVERRIDE=host.docker.internal`. Exit 0 in 1m 32s. XML recorded **13 fast tests and 2 integration cases**, all passed, zero skipped or failed. `python3 scripts/verify-neo4j-results.py` exited 0. The integration cases include embedded HTTP coverage and real Neo4j 5.24/5.26. Counts describe top-level cases, including Phase 1B helper execution within one case.
- Both `docker compose -p PROJECT config --quiet` and the same command with `-f docker-compose.import.yml` exited 0 with synthetic settings. Automatic approval rejected a fixed-name cleanup with volume removal before execution. A UUID-named run then hit a Windows port bind denial at 18180. Retried with fresh UUID-named projects and local API ports 18080/18081. Started each database with `up -d --wait SERVICE`, provisioned its role/UUID using `exec -T SERVICE cypher-shell`, and started each API with `up -d --build SERVICE`. Both retries exited 0. `python scripts/demo-smoke.py http://127.0.0.1:18080` verified **8 nodes and 2 hyperedges**. Import returned **403** on `POST /api/datasets` with the synthetic token unset. Compose `down` stopped these stacks. Disposable volumes were retained, and unrelated resources were untouched.
- No crafted security probes, customer data, deployment or live load tests were used. No representative benchmark harness/results were found. The verification fixture demonstrates semantics at small size and cannot substantiate the configured capacity.

## Hosted CI and governance

- Authenticated read-only `gh api repos/remo-dif/fraudgraph-investigator/rules/branches/main` returned all five required GitHub Actions contexts listed in the brief. `gh api repos/remo-dif/fraudgraph-investigator/git/ref/heads/feature/phase-1b-dataset-import` matched local HEAD. `gh pr list --head feature/phase-1b-dataset-import --state all` returned no PR. The exact-SHA GitHub check-runs query returned no check runs.
- CI and Security workflow triggers and the mandatory XML report check are unchanged from Phase 1A. Trivy is configured to report fixed High/Critical vulnerabilities, with `--exit-code 0` preserving a successful exit in the presence of findings. The effective required status checks therefore do not prove an absence of findings. [Protect main ruleset](https://github.com/remo-dif/fraudgraph-investigator/rules/18806113)
- The first independent `aquasec/trivy:0.71.1 fs /workspace --severity CRITICAL,HIGH --ignore-unfixed --exit-code 0 --timeout 90s` run exited 1 during filesystem analysis. A timeout is not a scan result.
- Retried with workspace caches excluded and `--timeout 150s --no-progress`. Independently repeated on a `git archive --format=tar HEAD` snapshot extracted in the scanner container using `trivy fs /review --severity CRITICAL,HIGH --ignore-unfixed --exit-code 0 --timeout 90s --no-progress`. Both exited 0 and reported zero matching vulnerabilities on the only language dependency target, `frontend/package-lock.json`. They did not inventory the resolved Java runtime dependencies or the built container images. Java/image vulnerability status remains unverified, and suppressed unfixed or development findings are outside this result.

## Remaining risks and corrective order

1. Close the ingress/body/admission gap and explicitly approve the raw CSV transport contract.
2. Establish real lifecycle contention and interrupted cleanup behavior, then require named Phase 1B cases in CI.
3. Sanitize global import errors and record minimal failure audit metadata. Measure the bounded synthetic resource envelope and total retention assumptions.
4. Obtain exact-head hosted results and inspect actual vulnerability findings before merge. A successful non-gating scan shows execution only.

Phase 1C retains typed search, reproducible dated evidence, bounded path plans, UI and export. Pilot gates retain production authentication and deployment, datastore privileges, TLS/private ingress, restore/retention, independent security verification and customer-data authorization. Neither phase is authorized by this review.

**REQUEST CHANGES**
