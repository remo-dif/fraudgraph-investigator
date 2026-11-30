# Security Notes

FraudGraph is synthetic-only and for trusted local development. Demo API operations do not enforce analyst authentication; synthetic CSV preview is a separate bearer-protected demo route. Do not expose the demo, Swagger or Neo4j ports to an untrusted network.

The opt-in import API uses a separate database and credentials. Its base Compose configuration exposes only a loopback API port, not a database port. It denies requests without a configured synthetic token, derives the actor server-side, checks dataset ownership and bounds upload admission. This is not production identity, tenancy, audit or a guarantee against privileged database access.

PR #29 merged the dependency remediation. The historical [MVC dispositions](reviews/phase-1b-spring-mvc-disposition.md) remain historical; proposal, fixed dependency version and maintainer closure are separate facts. No formal per-CVE closure was located in the reviewed records.

## Required Controls

- Authentication through JWT, OIDC, or a demo analyst identity provider.
- Authorization for case creation, case status updates, and detection runs.
- Audit logging for analyst actions.
- Safe error responses that avoid leaking implementation details.
- Environment-specific CORS configuration.
- Input validation for search, graph expansion, case mutation, and filter parameters.

## Suggested Roles

- `ANALYST`: read alerts, inspect graphs, create cases.
- `SENIOR_ANALYST`: update case status, escalate cases, run detections.
- `ADMIN`: manage configuration and seed/demo controls.

## API Hardening Priorities

1. Protect mutating endpoints.
2. Add request correlation IDs.
3. Remove raw exception messages from 500 responses.
4. Add structured audit events for case transitions.

