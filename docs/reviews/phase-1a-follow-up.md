# Phase 1A independent follow-up

**Verdict: REQUEST CHANGES.** The implementation fixes the original datastore, schema, and scoped persistence blockers. GitHub still does not enforce the mandatory merge checks.

Reviewed `ba3022f325b9080b3f18270a6e15f5bd74db10f9` on `feature/phase-1a-persistence-foundation` against the prior review of `027c2166c916688d4ff61eeef6dd265a03544425`. The worktree was clean before this report. This follow-up preserves the original review and the implementer's remediation record.

| Prior finding | Follow-up decision | Evidence and limits |
| --- | --- | --- |
| P1A-01 datastore identity | Resolved for synthetic development | `config/DatastoreIdentity.java:15–32` checks an independently provisioned role and UUID before either writer is constructed. `DatasetFoundationIntegrationTest.java:39–52` checks both reversed pairings using valid credentials and also checks unmarked and wrong-ID stores. The marker detects misrouting. It remains editable by a database administrator. |
| P1A-02 exact schema | Resolved | `DatasetFoundation.java:26–82` validates constraint signatures before DDL and verifies online indexes afterward. The integration test independently exercises the three duplicate keys and rejects a conflicting same-name constraint. Community existence checks remain at the write boundary. |
| P1A-03 scope and concurrency | Resolved for Phase 1A | The integration test distinguishes valid version and actor payloads, covers missing authority and metadata, and checks lifecycle state, edge/endpoint scope, rollback and competing writes. CSV retry and deletion races remain Phase 1B. |
| P1A-04 public routes | Deferred gate | Import HTTP still denies all requests. Legacy repository auto-configuration is disabled in `application-import.yml:1–7`. The internal fixture identity is not an HTTP identity provider. Keep server-assigned dataset IDs, actor mapping, and write-side absence parity gated on the first public ingestion route. |
| P1A-05 mandatory verification | CI implementation resolved, merge enforcement open | The workflow clears stale results, forces execution, verifies named test cases and publishes reports. The demo smoke checks readiness and asserts seed content. See F1 below for live GitHub enforcement evidence. |
| P1A-06 documentation | Partially resolved, nonblocking | README and testing docs describe the new gates. The canonical status table still mixes baselines and phases. See F2. |

Java paths above refer to the corresponding production or test source under `backend/src`.

## Findings

### F1 · Medium · Merge-blocking — GitHub does not enforce required checks

- **Evidence:** `.github/workflows/ci.yml:64–96` runs `Neo4j Community integration` and makes the Compose smoke depend on it. `docs/testing.md:5–16` requires configuring the check on `main`. The authenticated GitHub CLI call to `repos/remo-dif/fraudgraph-investigator/rules/branches/main` returned an empty rule list. The classic required-status endpoint returned HTTP 404 with the message `Branch not protected`.
- **Impact:** A failing, missing, or still-running job can be bypassed at merge. A green run for this SHA would establish execution but would not enforce the gate on future changes.
- **Correction:** Configure an active ruleset or branch protection on `main` requiring the Neo4j integration check and the applicable CI and security checks under `AGENTS.md`.
- **Acceptance:** Verify the effective GitHub rules list the required check names and that the current PR head has successful required checks. Leave ruleset changes to an authorized maintainer.

### F2 · Low · Nonblocking — The authoritative status table still lists delivered work as planned

- **Evidence:** `docs/mvp-status.md:3–13` describes Phase 1A isolation and persistence as implemented, retains the pre-Phase 1A baseline, and lists those capabilities under Planned. The remediation record refers to its historical working tree.
- **Impact:** Readers can mistake existing controls for future work or attribute earlier working-tree results to the current SHA.
- **Correction:** Preserve the older baseline as historical context. Move the implemented Phase 1A subset into Implemented and attach local and hosted results to exact SHAs.
- **Acceptance:** The status table distinguishes the implemented synthetic foundation from pending merge enforcement, Phase 1B, and pilot authorization.

## Independent verification

- Inspected the remediation diff, test assertions, and repository workflow. `git diff --check 027c216..HEAD` produced no findings.
- Queried exact-SHA GitHub Actions and check runs and inspected effective `main` rules and classic required-status protection through read-only API calls.
- A fresh disposable Docker run of `gradle :backend:clean :backend:test :backend:neo4jIntegrationTest --no-daemon --no-build-cache --rerun-tasks` passed in 1m 29s. `python3 scripts/verify-neo4j-results.py` confirmed both mandatory cases with no skips or failures. Both Compose configurations passed `config --quiet`. The follow-up did not separately start the Compose stacks locally.
- Hosted backend, frontend, Neo4j integration and Trivy checks passed on the reviewed SHA. The hosted Compose smoke was in progress at the last check. [CI run](https://github.com/remo-dif/fraudgraph-investigator/actions/runs/46146949849) · [Security run](https://github.com/remo-dif/fraudgraph-investigator/actions/runs/46146949825)

No application changes, repository settings changes, commit, push, merge, or deployment were performed.
