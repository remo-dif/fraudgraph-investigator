# Portfolio Consolidation Verification

**READY FOR PORTFOLIO REVIEW.** The post-merge demo verification used `main` at `589a09d405e8e7ae327331d44f3b4925f2a4da41`, the merge of [PR #30](https://github.com/remo-dif/fraudgraph-investigator/pull/30). This is readiness for review, not approval for wider publication or deployment. The documentation worktree was fast-forwarded to this revision; it contains no application source changes. No portfolio commit, push or deployment was performed.

## Files and Reconciliation

- `README.md`: portfolio scope, current architecture, synthetic limits, verified walkthrough and captures.
- `docs/mvp-status.md`, `docs/mvp-roadmap.md`, `docs/target-architecture.md`: distinguish shipped isolated imports from deferred imported-data investigation. Record merged Boot 4 and the historical nature of prior plans.
- `docs/testing.md`, `docs/security.md`, `docs/technical-debt-report.md`: reconcile six required XML cases, runtime controls versus pilot requirements, and known demo failures.
- `docs/portfolio/`: engineering case study, interview guide, video script and maintenance policy.
- `docs/assets/screenshots/`: six Chrome captures at 1440 × 1000 from the post-merge synthetic demo, including the alert queue. No video was recorded.

Historical reports and ADRs were preserved. A local, untracked independent migration review was read as evidence and left untouched in its original checkout, not included in these deliverables.

## Post-Merge Verification

On `589a09d`, built and started the demo with `docker compose up -d --wait neo4j` and `docker compose up -d --build backend frontend` under the dedicated project `fraudgraph-portfolio-final`. Used fresh synthetic volumes, an operator-provisioned marker and loopback-only API/frontend ports (28084/25176); Neo4j had no published ports.

- `python scripts/demo-smoke.py http://127.0.0.1:28084` passed: five seeded alerts, their timelines and event projections, and the seeded case graph with 18 nodes and six hyperedges.
- In Chrome via Playwright Core, dashboard → Alerts displayed five rows. Opening **Shared device mule cluster** loaded the investigation timeline. **Create case** returned HTTP 201; a same-origin API request from that browser changed the case status to `TRIAGED` (HTTP 200). The status change was an API call, not a UI control.
- Also rendered the graph for `acct-003`, the hypergraph for `case-seed-001`, and the search results for `acct` (25 matches). Captured all six screenshots before creating the synthetic case. This does not cover responsive layout, all graph interactions or all browser workflows.
- PR #30's [CI](https://github.com/remo-dif/fraudgraph-investigator/actions/runs/46452055302) and [Security](https://github.com/remo-dif/fraudgraph-investigator/actions/runs/46452055229) were green on the reviewed PR head `91fa51b`, not on the merge SHA used for the local browser retest. The review verified six mandatory Neo4j integration cases without failures or skips. The full suites and scanner were not repeated in this post-merge portfolio run.

## Historical Verification Run

The original assessment used `b0abd13b79981b0c7faf2cd5df5115ce76029d31`. GitHub confirmed PRs #27, #28 and #29 had merged by that revision. The following results are retained as a baseline, not current defects.

Environment: Windows/PowerShell, Docker Desktop Linux containers, Gradle 8.14.3 on JDK 21, Node 24.20.0/npm 11.19.0 locally (CI and frontend Dockerfile use Node 22), Python 3.12.6, installed Chrome with Playwright Core. Demo used fresh project-specific Neo4j volumes, a synthetic datastore marker and loopback ports (frontend 25173, API 28080). No user volumes were reused or deleted. The stack was stopped after checks; its disposable volumes were retained.

| Command or check | Result |
| --- | --- |
| `gradle :backend:clean :backend:test :backend:neo4jIntegrationTest --no-daemon` in `gradle:8.14.3-jdk21`, with Testcontainers access to Docker | Passed compile, fast tests and Neo4j task. Fast-test XML count was not separately collected in this rerun. |
| `python3 scripts/verify-neo4j-results.py` in the same clean test run | Six mandatory cases verified with no skips or failures. |
| `npm ci`, `npm test`, `npm run build` in `frontend/` | Passed; three tests and production assets built. Install audit reported 11 findings across all dependency scopes (4 moderate, 5 high, 2 critical); not triaged here. |
| `npm audit --omit=dev` | Zero findings at execution time; not equivalent to a toolchain or runtime image scan. |
| `docker compose -p fraudgraph-portfolio -f docker-compose.yml config --quiet`; `docker compose -f docker-compose.import.yml -f scripts/phase-1b-capacity.compose.yml config --quiet` | Passed. Import lifecycle was exercised by Testcontainers, not by a fresh import Compose deployment in this run. |
| Demo Compose `up -d --wait neo4j`, provisioned marker, then `up -d --build backend frontend` with a loopback-only override | Passed. |
| `python scripts/demo-smoke.py http://127.0.0.1:28080` | Passed: seeded dashboard, 8 hypergraph nodes and 2 hyperedges. |
| Chrome via Playwright Core | Dashboard typologies; direct `/investigations/alert-002` with timeline; graph neighborhood for `acct-003`; hypergraph event groups for `case-seed-001`; `/search` with `acct` and 25 matches. Alerts page showed an error; normal list request returned 500. |
| Case creation and status update | Browser create on alternate verification origin returned 403. Direct API `POST /api/cases` returned 201, followed by `PATCH /api/cases/{id}/status` returning 200 with `TRIAGED`. Browser mutation at documented default origin was not tested. |

The baseline smoke did not assert alert queue success. The demo exception disclosure was confirmed on a normal list request; malformed JSON and invalid enum behavior were assessed from source in this run. PR #30 extended the smoke and addressed the observed demo defects.

## Prior Evidence and Governance

The Boot migration candidate `abf070cdea5dc7c9af1f52c6a5abed2f9539e49f` passed [CI](https://github.com/remo-dif/fraudgraph-investigator/actions/runs/46290294744) and [Security](https://github.com/remo-dif/fraudgraph-investigator/actions/runs/46290294726) on that candidate SHA. Its independent evidence reported JAR Framework 7.0.11, zero filtered High/Critical runtime image results, compatibility with populated synthetic stores and three synthetic runs with 24.4–26.0% Neo4j lifetime-peak headroom. At 1,536 MiB Neo4j / 512 MiB API there were no observed memory limit events, OOM kills or restarts. First cleanup was 2,250–2,547 ms on the candidate and 2,531 ms on the baseline. This is historical exact-candidate evidence, not a new scan or benchmark at the merge SHA. It does not establish production capacity.

Separate closure recommendations exist for CVE-2026-47884 and CVE-2026-47890. No formal maintainer closure was located in the reviewed records or PR #29 reviews and comments. Keep the historical dispositions unchanged until the maintainer records separate decisions.

## Publication Review

GitHub reports the repository is already public and has no detected license; no tracked repository-wide license was found at the reviewed revision. Do not infer permission to redistribute or claim legal independence. The maintainer should confirm rights, third-party obligations and licensing before wider distribution, with professional advice if ownership is unclear.

The new prose and captures were checked for machine paths, credentials and non-synthetic material. Seeded names and identifiers are fictional fixtures; no employer systems or customer sources were accessed. This is not an audit of all Git history, assets or third-party terms.

## Remaining Work

No open technical blocker was found for the verified synthetic walkthrough. Before wider promotion, confirm publication rights and licensing. Keep dependency tooling triage and the two formal CVE closure decisions separate from the portfolio review. Phase 1C, the proposed UI audit and public deployment remain out of scope.
