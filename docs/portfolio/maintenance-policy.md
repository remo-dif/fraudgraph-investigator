# Maintenance Policy

Maintain the portfolio as a reproducible engineering example. Prioritize material security fixes, reproducible setup, severe demo regressions and the five CI gates. Keep dependency changes scoped and supported; check applicability rather than treating an informational scan as a passing security review.

Use short-lived branches and independent review for security-sensitive changes. Keep historical assessments immutable; append current evidence and record individual CVE decisions. A change to data boundaries requires real Neo4j integration checks and an updated threat model.

Run only synthetic fixtures. Do not introduce public hosting, customer data, speculative product features, new infrastructure or a commercial roadmap. Phase 1C requires separate authorization. Keep known limitations visible in the README and debt register.

Before external distribution, confirm repository visibility, licensing and third-party obligations, and review the exact artifacts for secrets, private paths and non-synthetic material. Do not assume unrestricted reuse.
