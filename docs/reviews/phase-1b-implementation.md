# Phase 1B Implementation Record

Branch `feature/phase-1b-dataset-import`, based on PR #27 merge `0fa8fc4eec990df9190eac063255d999bf1712ee`. Phase 1B remains in progress. No customer data may be used.

## Increment

1. Reuse the canonical normalization parser with an allowlisted template, configured row cap, full accepted-row provenance and a redacted SHA-256 validation response.
2. Create server-assigned dataset IDs under a server-derived actor. Revalidate bytes and mapping/contract identity on publication. Use one transaction over an owner-checked dataset lock to publish immutable versions and their unique attempt keys.
3. Revoke under the same lock. Commit the DELETING state before scoped cleanup and retain an owner-bound DELETED tombstone. Retry resumes cleanup. One HTTP operation is admitted at a time per development process.

`CanonicalDataset.java`, `DatasetImport.java`, `DatasetImportController.java` and `PreviewSecurity.java` implement this increment. `DatasetFoundation.java` uses its existing exact signature and backing index validation for four additional graph identities and one attempt identity. Imported typed identifier edges represent observations. Shared identifiers do not merge accounts.

## Limits and scope decision

The development endpoint accepts raw CSV only and disables multipart in the import profile. This deviates from the requested multipart transport and removes multipart spool storage from this deployment. The demo preview remains multipart. The import limits are provisional: 64 KiB per body, 100 logical data records, canonical headers only, 256 characters per mapped scalar, ten versions per dataset, one admitted HTTP operation and a ten-second Neo4j transaction deadline. The byte cap bounds parser allocation before individual field validation. Neo4j retries transient managed transactions with a two-second retry window; that window is not an end-to-end deadline.

The synthetic token is opt-in, derives a single fixed server-side actor, and does not constitute a production identity provider. Import and demo datasets stay on separate instances. Data already delivered to clients, storage media and backups are outside the deletion guarantee. Retention and restore filtering are pilot gates.

## Verification and outstanding work

The contention remediation uses a dedicated dataset write-lock property and reads the lifecycle in a separate statement after acquiring the lock. The first coordinated test failed in the revoke-first ordering before this correction. The named `serializesPublicationAndRevocationInBothOrders()` test now observes the competing transaction blocked in Neo4j, checks both orders and rejects publication after revocation. It also injects a failure before cleanup commit, verifies that the graph rolls back while the dataset remains DELETING, then retries cleanup and checks the tombstone and absence of relationships. A separate dataset retains its account-to-event path through both races. The XML verifier requires the new case. The backend suite and all three required Neo4j cases passed locally in 1m 39s using Gradle 8.14.3/JDK 21 and Docker-backed Neo4j. HTTP response-completion semantics remain a separate acceptance gate.

The first review remediation disables form and multipart parsing on the import profile and separates CSV admission from dataset creation and revocation. Tomcat bounds worker and connection counts and applies a two-second upload idle timeout. The controller checks a five-second body budget between reads, with up to one final idle read interval. These are development limits. Slow headers and end-to-end response deadlines still require ingress controls before a pilot. Import-scoped MVC errors return stable codes without exception messages. The independent review is preserved in [phase-1b-review.md](phase-1b-review.md).

The local backend suite, both Neo4j integration cases and XML verifier passed on the remediation working tree (1m 33s in the Gradle 8.14.3/JDK 21 container). The embedded HTTP test verifies 415 for multipart, 429 during an admitted stalled CSV upload, 204 for deletion during that upload, bounded connection termination and 404 on the subsequent validation. The test does not guarantee a specific HTTP status from the connector on incomplete traffic. Both Compose models validated.

The mandatory suite retains Phase 1A startup, schema and scope checks and adds synthetic publication, provenance, concurrent retries, correction, deletion, and embedded HTTP assertions. Run locally in Gradle 8.14.3/JDK 21 with Docker available:

```bash
gradle :backend:clean :backend:test :backend:neo4jIntegrationTest --no-daemon --no-build-cache --rerun-tasks
python3 scripts/verify-neo4j-results.py
docker compose config --quiet
docker compose -f docker-compose.import.yml config --quiet
git diff --check
```

Both Compose configurations validated with a synthetic import password. The first Gradle run failed on an overly narrow Java map type in the new test; it was corrected before rerunning.

Follow-up verification in the Gradle 8.14.3/JDK 21 Docker runner: `gradle :backend:test :backend:neo4jIntegrationTest --no-daemon` and `python3 scripts/verify-neo4j-results.py` passed, including both mandatory integration cases. A temporary constraint forced publication rollback after writes had begun. The test observed only the pre-existing dataset and no scoped relationships, then published successfully on retry. A seeded DELETING state modeled interrupted cleanup and verified revocation, retry and tombstone-only state. An embedded HTTP test confirmed invalid timestamps return 422 without returning uploaded values.

Outstanding before Phase 1B acceptance: measure increasing skewed fixture sizes and aggregate resource use; finish negative HTTP cases, interrupted requests and admission contention; verify concurrent deletion and publication; add safe failure audit metadata. Decide whether to accept the raw-CSV transport instead of multipart. Hosted CI and vulnerability scan findings remain unverified. Phase 1C search and reporting are deferred.
