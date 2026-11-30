# Technical Debt Register

## Current Portfolio Priorities

| Finding | Evidence and impact | Suggested follow-up |
| --- | --- | --- |
| Automated browser coverage | The public smoke checks the queue, investigation timelines and hypergraph evidence, but does not run the complete browser walkthrough. | Keep the manual portfolio check; consider a small browser regression test on a separate authorized branch. |
| Dependency tooling and publication (maintenance) | npm install audit reported findings across the full dependency tree. No repository-wide license was found. | Triage toolchain findings separately and obtain an explicit publication and licensing decision. |

## Historical Demo-Era Observations

[PR #30](https://github.com/remo-dif/fraudgraph-investigator/pull/30) resolved the seeded alert queue failure, demo parser and unexpected-error disclosure, and same-origin case mutations on the alternate frontend port. The [portfolio verification report](reviews/portfolio-consolidation.md) distinguishes the original failures from the post-merge retest.

The sections below preserve the original demo-era observations. They are not all current; in particular mandatory Neo4j integration tests now cover import persistence and lifecycle behavior.

## Critical Debt

- API endpoints are unauthenticated and unaudited.
- Unexpected backend errors can expose internal exception messages.
- Hypergraph modeling is new and should become the primary investigation abstraction for multi-entity events.

## High Debt

- `GraphQueryRepository` mixes query execution, mapping, dashboard metrics, alert detail, search, graph traversal, and detection rules.
- Seed data and constraints are embedded in startup code.
- Repository tests currently verify source strings rather than Neo4j behavior.
- Frontend is page-oriented rather than feature-oriented.

## Medium Debt

- Graph visualization contains layout decisions in rendering components.
- Detection rules are synchronous and request-time.
- CORS is local-development focused.
- Docker images are optimized for developer convenience, not production deployment.

## Low Debt

- Screenshot placeholders still need real captures.
- Documentation should be expanded with a developer onboarding guide and deployment notes.
- Keyboard shortcuts and deeper accessibility affordances are not yet implemented for graph workflows.

