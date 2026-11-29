# Spring Boot 4 migration

## Decision and scope

**Spike: PROCEED WITH DOCUMENTED COMPATIBILITY WORK.** Both profiles start on Java 21 and the existing Neo4j Community versions. The candidate stays on the servlet stack and does not change the API design, schema, security policy, Compose configuration, or GitHub required checks. It does not authorize Phase 1C, real customer data, or deployment.

The reason for migrating is to obtain the open-source Spring MVC fixes for [CVE-2026-47884](https://spring.io/security/cve-2026-47884/) and [CVE-2026-47890](https://spring.io/security/cve-2026-47890/). Both advisories identify Spring Framework 7.0.9 as the fixed OSS release on that line. The smaller Boot 3.5 / Framework 6.2 path was checked against the [Spring release calendar](https://spring.io/projects/); the newer 3.5.18 / 6.2.21 releases require enterprise support. The candidate packages 7.0.11; historical Phase 1B assessments stay unchanged.

## Compatibility and inventory

Baseline source: merged `main`, `4b873ed4078f992ce022417a83bd3d219b47c7d7`. Candidate evidence below is from the local working tree based on that revision, not an exact-commit build or hosted CI run.

| Component | Baseline | Candidate | Compatibility and risk |
| --- | --- | --- | --- |
| Java / Gradle | 21 / 8.14.3 | Unchanged | Meets [Boot Gradle requirements](https://docs.spring.io/spring-boot/4.1/gradle-plugin/index.html). |
| Boot / dependency-management plugin | 3.5.16 / 1.1.7 | 4.1.3 / 1.1.7 | [Modular starters and package moves](https://github.com/spring-projects/spring-boot/wiki/Spring-Boot-4.0-Migration-Guide); moderate startup and test wiring risk. |
| Spring Framework | 6.2.19 | 7.0.11 | Managed as a family; the packaged MVC, Web, Context, Core, Beans, AOP, Expression and TX modules are all 7.0.11. No Framework override. |
| Spring Security | 6.5.x | 7.1.3 | [Security migration guide](https://docs.spring.io/spring-security/reference/migration/); unchanged application filters and rules, verified with embedded HTTP. |
| Spring Data Neo4j / driver | 7.5.13 / 5.28.13 | 8.1.3 / 6.1.0 | [Driver compatibility with Neo4j 5.x](https://neo4j.com/docs/java-manual/current/install/). Same demo 5.24 and import 5.26 servers; startup and transactional regressions exercised. |
| Jackson | 2.21.7 override | Jackson 3.1.8; annotations 2.21 | [Boot 4 Jackson configuration](https://docs.spring.io/spring-boot/4.1/appendix/application-properties/index.html); HTTP serialization defaults retained, no Jackson 2 databind runtime. Highest remaining contract risk is untested DTO variants. |
| springdoc / Swagger UI | 2.10.1 | 3.2.1 / 5.35.1 | [springdoc compatibility matrix](https://springdoc.org/); direct springdoc dependency; OpenAPI 3.1 generated in demo. |
| Tomcat / Netty | 10.1.59 / 4.1.137.Final overrides | 11.0.27 / 4.2.20.Final | Managed by the [Boot BOM](https://docs.spring.io/spring-boot/4.1/appendix/dependency-versions/coordinates.html). Validate connector behavior, driver transport and container memory, not just compilation. |
| Validation / CSV | Boot-managed Hibernate Validator / Commons CSV 1.14.1 | Hibernate Validator 9.1.6.Final / Commons CSV 1.14.1 | Validation starter and direct CSV dependency retained; no CSV format change. |
| Testcontainers / JUnit / Mockito | Boot-managed | BOM: 2.0.5 / 6.0.3 / 5.23.0 | Neo4j test module uses Testcontainers 2 coordinates, while JUnit Platform and Mockito Jupiter remain the test runner and mocking integration. |

Packaged runtime versions above are from `jar tf backend/build/libs/*.jar`. Framework, Security, SDN, driver, Tomcat, Netty and Jackson are transitive. Commons CSV and springdoc are versioned directly. Jackson, Netty and Tomcat overrides were removed in the candidate in favor of the coordinated Boot BOM; final acceptance requires runtime scan evidence, not just version comparison.

## Implementation and security boundaries

- Use the servlet Web MVC starter and its MVC test module, and explicitly include the Security test module for the MVC slice. Without that test module all three preview slice tests failed to initialize; after adding it the suite passed.
- Update Boot package imports for the embedded Tomcat factory and servlet web server context. Move the import-profile Neo4j repository auto-configuration exclusion to its new package. The integration suite confirms that the demo case repository does not appear in import.
- Use Jackson 3 in the application and integration test parsers. Set `spring.jackson.use-jackson2-defaults: true` to preserve the previous default behavior on Jackson 3, not to install the legacy mapper. Remove the setting only with a deliberate API contract change or evidence of equivalent serialization.
- Preserve profile-specific default-deny rules, token checks, trusted synthetic actor identity, dataset ownership, CORS, CSRF and redaction decisions. Existing effective mapping checks pass against both application contexts and cover wildcard controller mappings, SSE/fragments and XSLT view beans.
- No datastore migration, new schema labels or volume deletion. Fresh disposable stores were tested; a pre-migration persistent volume was not replayed.

## Local regression evidence

| Check | Result |
| --- | --- |
| `gradle :backend:clean :backend:test :backend:neo4jIntegrationTest :backend:bootJar --no-daemon` on Gradle 8.14.3 / JDK 21 | Passed; 15 fast tests, 6 Neo4j cases. |
| `python3 scripts/verify-neo4j-results.py` | Verified all 6 named mandatory Neo4j cases with no skips. Existing integration assertions cover datastore identity, schema, scoped persistence, publication, rollback, cleanup, request budgets and connector flush. |
| `npm test`, `npm run build`, `npm audit --omit=dev` | Passed; 3 frontend tests, TypeScript and Vite production build, no production dependency audit findings. |
| Demo, base import, and capacity-overlay `docker compose config --quiet` | Passed. Base import API stays loopback-only and Neo4j has no published ports; the capacity-only overlay adds loopback Neo4j HTTP. Demo retains its existing port publication and is not a hardened deployment. |
| `docker compose -p spring4-spike build backend frontend` | Passed; both runtime images built from local candidate source. |
| Demo Compose / `python scripts/demo-smoke.py http://localhost:18080` | Passed readiness and seeded dashboard/hypergraph checks (8 nodes, 2 hyperedges), frontend deep link and API proxy, and demo OpenAPI JSON (3.1.0). |

The embedded HTTP suite verifies JSON payloads for successful and redacted error responses, including import digests and identifiers. An import Compose check returned 403 for both `/v3/api-docs` and `/swagger-ui/index.html`. This plus the demo smoke is targeted contract coverage, not an exhaustive old-versus-new JSON diff or a full frontend browser walkthrough. Interactive Swagger UI and a complete OpenAPI schema diff have not been independently verified.

## Capacity and scans

Three candidate Compose runs used the Phase 1B harness and its unchanged 1,536 MiB Neo4j / 512 MiB API budgets, 256 MiB Neo4j heap and 128 MiB page cache. Each run used separate containers and exercised both lock orders, rollback, retry and cleanup on the 100-record fixture. An initial invocation before API readiness is excluded. The historical comparison is from the three Phase 1B 1,536 MiB reports, not a newly built baseline. Raw candidate JSON is under the ignored `build/spring4-verification/` directory.

| Metric (range over three runs) | Historical Phase 1B | Local migration candidate |
| --- | ---: | ---: |
| Peak sampled API | 236–242 MiB | 234–235 MiB |
| Peak sampled Neo4j | 1,120–1,157 MiB | 1,109–1,177 MiB |
| Lifetime kernel peak API | 240–250 MiB | 239–241 MiB |
| Lifetime kernel peak Neo4j | 1,137–1,198 MiB | 1,131–1,186 MiB |
| Neo4j headroom at lifetime peak | 22.0–26.0% | 22.8–26.4% |
| Maximum synchronized paired sample | 1,351–1,391 MiB | 1,335–1,406 MiB |
| Publish after releasing lock | 78–343 ms | 94–313 ms |
| Failed publication with rollback | 234–734 ms | 265–703 ms |
| Cleanup after rollback retry | 109–265 ms | 125–297 ms |
| Publish-first cleanup | 672–1,828 ms | 640–2,703 ms |

The runs used cgroup v1 and recorded no `failcnt` increments, OOM kills, or restarts. The paired sample is not an aggregate kernel peak. The slowest cleanup was above the historical range in one trial; the other two run maxima were 1,578 ms and 1,500 ms. Keep this observation for exact-SHA retests; the synthetic memory budget held and does not establish a production latency or capacity limit.

Local runtime image manifest-list digests:

- Backend: `sha256:65d0f18995b92a8fa22703882ca8d4143805985fe7e7fa5658b14bc31be79300`. Temurin Java 21 runtime base: `sha256:d77e090ae1f6970c047b443c6f0a6c1358b0426d44432bb5a7753408cd43de0d`.
- Frontend: `sha256:18088e8c3a38a6d90bd9a9eadb1b6247ece62c2c6f567daa57e7bc0e0e88b8c6`. Nginx Alpine runtime base: `sha256:8eb04fe3b385090e9aa02961f77398ad09b6bf33ab07f6669a5bb7acce22c0d3`.

Neither image has an OCI source revision label; these are working-tree builds. Scan method: `docker save --output <image>.tar <image>`, then Trivy 0.71.1 `image --input /reports/<image>.tar --scanners vuln --severity HIGH,CRITICAL --timeout 420s --no-progress --format json --output /reports/<image>.json`, with only the reports directory mounted. No findings are suppressed.

| Local scan, 2026-11-29 | Image config ID | Coverage | High | Critical |
| --- | --- | --- | ---: | ---: |
| Backend (17:12:15 UTC) | `sha256:2d808293ccafcc41eb722dbbff4a71dcddcb8e7cb0c15461ea997b783d74c029` | Ubuntu, nested Java JARs, Go binary | 0 | 0 |
| Frontend (17:12:45 UTC) | `sha256:0a965219f269dfc7f303155c3267fdf564f3d14b3a0d363de723e44fb13689c6` | Alpine OS packages; no language-specific package files detected | 0 | 0 |

Trivy downloaded `mirror.gcr.io/aquasec/trivy-db:2` for both scans and `mirror.gcr.io/aquasec/trivy-java-db:1` for the backend; download completed at 17:09:36/17:12:15 UTC for the backend, and at 17:12:41 UTC for the frontend advisory DB. DB content digests and internal update timestamps were not retained by these ephemeral scanner runs. Trivy warned Alpine 3.24 was not on its EOL list. The frontend image scan does not inventory bundled browser dependencies.

Both target CVEs are absent from the local scan and the Java archive contains only Spring MVC 7.0.11. The prior Jackson, Netty and Tomcat High/Critical findings did not reappear. No new High/Critical image finding needs a local disposition. This is scanner evidence at the stated severity filter and database state, not proof of a vulnerability-free runtime.

## Rollback and acceptance

Before merging, commit the candidate on its feature branch, rebuild and scan the exact SHA, confirm all five existing required checks and send the evidence for independent review. Record individual maintainer dispositions for any open applicable High/Critical finding. Recommend superseding both historical Spring MVC findings only after exact-SHA runtime evidence confirms remediation; do not approve any historical disposition retroactively.

If a regression is found before merge, stop and keep the branch isolated. After a merge, use a revert PR and redeploy the last verified baseline images for the synthetic environment. Preserve each datastore volume and its identity; do not roll back by clearing data. Verify the persisted schema and both profiles before reopening the environment.
