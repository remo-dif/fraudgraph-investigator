# Phase 1B Spring MVC disposition proposal

Status: pending independent maintainer approval. No scanner suppression or dependency major upgrade is proposed.

Baseline: clean `cc9133b` followed by working-tree verification changes. Gradle runtimeClasspath and the Boot JAR both resolved `org.springframework:spring-webmvc:6.2.19` and `spring-web:6.2.19`. The packaged JAR has no spring-webflux library. The Spring Boot dependency path is servlet starter web 3.5.16 and springdoc MVC 2.10.1.

The mandatory Neo4j integration suite started both profiles and inspected the effective servlet RequestMappingHandlerMapping types, registered patterns and media conditions. Neither profile registered wildcard controller mappings, SSE production, emitter/fragment return types, XsltView or XsltViewResolver beans, or a reactive dispatcher on the classpath. The demo includes the SpringDoc UI redirect and static resources. Those resource handlers are separate from controller view-name resolution. The import profile disables SpringDoc. Static inspection covered the controllers, MVC customization and profile configuration. No exploit reproduction was performed.

| Advisory | Severity and prerequisite | Proposed decision | Invalidation and residual risk |
| --- | --- | --- | --- |
| [CVE-2026-47884](https://spring.io/security/cve-2026-47884/) | Trivy Critical, vendor Medium. Affected MVC artifact is present. Spring requires XSLT view rendering and a catch-all mapping that derives a view name implicitly. | Not applicable to the verified demo/import configuration, pending independent approval. Spring lists OSS 7.0.9 and Enterprise 6.2.20 as fixed. | Reassess for any new XSLT view or resolver, implicit view naming, dynamic view integration, wildcard controller mapping, or dependency/profile change. Classes remain in the packaged affected library. |
| [CVE-2026-47890](https://spring.io/security/cve-2026-47890/) | Trivy Critical, vendor Low. The MVC artifact is present; Spring additionally requires SSE view fragments and attacker-controlled data reaching other users. | Not applicable to the verified demo/import configuration, pending independent approval. Spring lists OSS 7.0.9 and Enterprise 6.2.20 as fixed. | Reassess if adding SSE/emitter, streamed fragments, reactive mappings, custom streaming returns or cross-user broadcasting. The tests are regression guardrails, not proof about arbitrary future code or conditional configurations. |

Maintainer review should record the exact candidate SHA and image digest, the two CVEs, the approved profile scope, the evidence reviewed, an owner and a reassessment date. A change to ingress that does not add the vulnerable server-side feature does not widen this proposal to customer-data use. Keep the full scanner findings visible and re-evaluate for the pilot.

## Independent technical review

The delegated ECC security-reviewer corroborated both proposed dispositions against the linked vendor advisories and the demo/import source. For CVE-2026-47884, the inspected MVC handlers and bean types show no XSLT rendering path with catch-all mapping and implicit view naming. For CVE-2026-47890, they show no SSE fragment rendering path. WebFlux absence is corroborating evidence only, since the advisory also covers Spring MVC. The mapping guard inspects the named servlet handler mapping and declared return/media types. It does not cover arbitrary dynamic view resolvers or custom functional mappings, so the recommendation relies on the accompanying source review and is limited to the inspected configuration.

**Recommendation for each CVE:** accept configuration-scoped non-applicability once the exact candidate and its image are verified. The reviewer did not execute tests or approve either disposition on behalf of the maintainer. Formal decisions, ownership and a reassessment date remain pending. Retain both findings in scan output.

Local corroboration after the review: the lead verification ran `gradle :backend:neo4jIntegrationTest --tests "*DatasetFoundationIntegrationTest.verifiesPhysicalIsolationAndScopedPersistence" --no-daemon --no-build-cache --rerun-tasks` with Docker-backed Neo4j and Gradle 8.14.3/JDK 21. The selected test passed in 1m 34s and evaluated the mapping guard in both started profiles. This is evidence for the local working tree based on `cc9133b`. Exact-candidate evidence remains pending.
