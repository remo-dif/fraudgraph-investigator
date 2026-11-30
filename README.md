# FraudGraph Investigator

FraudGraph Investigator is an engineering portfolio project about a practical investigation problem: how can an analyst follow suspicious payments across accounts, devices and merchants without losing the context of each event? It combines a React analyst workspace with a Java API and a real Neo4j datastore seeded with fictional records.

**Scope:** the financial demo supports dashboard, alerts, investigation detail, entity search, graph and hypergraph exploration, and case mutations. An isolated, opt-in API validates and imports synthetic CSV. The demo does not search those imported datasets. This is not a commercial product, a production deployment, or a system approved for customer data.

**Stack:** Java 21, Spring Boot 4.1.3, Spring Security, Spring Data Neo4j and Cypher; React, TypeScript, TanStack Query and React Flow; Docker Compose, Testcontainers, GitHub Actions and Trivy.

[Engineering case study](docs/portfolio/fraudgraph-case-study.md) · [Demo script](docs/portfolio/demo-video-script.md) · [Verification evidence](docs/reviews/portfolio-consolidation.md)

## Architecture

```mermaid
flowchart LR
  Analyst["Fraud analyst"] --> UI["React + TypeScript frontend"]
  UI --> API["Spring Boot REST API"]
  API --> Services["Demo services / repositories"]
  Services --> Neo4j[("Seeded demo Neo4j")]
  Operator["Local synthetic CSV client"] --> Import["Same backend artifact, separate import profile"]
  Import --> Lifecycle["Token gate / validation / version publication"]
  Lifecycle --> ImportDb[("Separate import Neo4j")]
```

## Data Model

```mermaid
flowchart LR
  Customer["Customer"] -->|OWNS| Account["Account"]
  Account -->|USED| Card["Card"]
  Account -->|INITIATED| Transaction["Transaction"]
  Transaction -->|SENT_TO| Merchant["Merchant"]
  Transaction -->|TRANSFERRED_TO| Account
  Account -->|LOGGED_IN_FROM| Device["Device"]
  Device -->|USED_IP| IP["IP Address"]
  Alert["Alert"] -->|FLAGS| Transaction
  Case["Case"] -->|CONTAINS| Alert
```

## What Is Included

- 20 customers, 30 accounts, 15 devices, 10 merchants, and more than 100 transactions.
- Suspicious patterns for shared devices, circular transfers, merchant concentration, sub-threshold structuring, and proximity to previously suspicious entities.
- Spring Boot REST API with controllers, services, repositories, DTOs, mappers, validation, and exception handling.
- Cypher queries for shared devices, circular transfers, high-risk merchants, connected accounts within 2 hops, and suspicious transaction clusters.
- React Router pages for dashboard, alerts, investigation detail, graph explorer, and search.
- TanStack Query data access and React Flow graph visualization.
- Docker Compose setup for frontend, backend, and Neo4j.
- Focused backend and frontend tests.

### Engineering Highlights

- **Event-centric hypergraph:** a payment is a virtual hyperedge with typed participant roles such as payer, merchant and device. Neo4j stores ordinary nodes and relationships; the API projects them and React Flow renders an event node with participant links. This keeps payment context without a second database.
- **Controlled import:** a fixed CSV contract produces a digest-bearing validation receipt. Publishing binds the receipt to the submitted bytes and creates a scoped immutable version with source observations. Equivalent retries are idempotent; revocation precedes resumable cleanup.
- **Security boundaries:** separate Neo4j instances, credentials and datastore identity markers guard against accidental routing. Import is loopback-bound, bearer-gated and owner-scoped. The financial demo is not an authenticated analyst system; keep it on a trusted local host.
- **Local capacity:** three exact-candidate runs on `abf070c` retained **24.4–26.0% Neo4j headroom** at kernel peak with 1,536 MiB Neo4j and 512 MiB API limits. No limit events, OOM kills or restarts were observed. These results cover only the synthetic workload, not production throughput. See the [verification report](docs/reviews/portfolio-consolidation.md).

## Run Locally

Prerequisites:

- Docker Desktop
- Java 21 and Node 22 only if running services outside Docker

```bash
cp .env.example .env
docker compose up -d --wait neo4j
# Provision the datastore identity once before starting the API (see below).
docker compose up --build
```

Open:

- Frontend: [http://localhost:5173](http://localhost:5173)
- API Swagger UI: [http://localhost:8080/swagger-ui.html](http://localhost:8080/swagger-ui.html)
- Neo4j Browser: [http://localhost:7474](http://localhost:7474)

Default Neo4j credentials are in `.env.example`.

### One-time datastore bootstrap

Use a new UUID for each development datastore. Configure `DEMO_DATASTORE_ID` in the shell or untracked `.env`. As a separate operator action against the intended demo instance, run Cypher below with the same UUID in place of the example. For the bundled database, use `docker compose exec neo4j cypher-shell -u neo4j` and enter the configured password when prompted.

```cypher
CREATE (:FraudGraphDatastoreIdentity {
  role: 'demo', instanceId: '25a53ccc-5680-4303-a611-10aa3a483557'
});
```

Provision exactly one marker. Inspect the marker on an existing volume before restarting the API. A missing, duplicate or mismatched marker blocks startup; the API never creates or replaces it. An administrator with write access can change the marker, so this check detects misrouting and does not protect against a compromised database administrator.

### Isolated import development profile

The Phase 1B synthetic API is opt-in via a random `FRAUDGRAPH_SYNTHETIC_IMPORT_TOKEN` of at least 32 UTF-8 bytes and uses the loopback-bound import Compose service. Send it as a Bearer header. Create a dataset with `POST /api/datasets`, then POST a canonical raw `text/csv` body to `/api/datasets/{id}/validation`. POST the same bytes to `/api/datasets/{id}/versions` with `X-Content-Sha256`, `X-Mapping-Sha256`, `X-Contract-Version` from validation and a stable `X-Source-Namespace`. Use `DELETE /api/datasets/{id}` to revoke and remove the graph. See the [Phase 1B implementation record](docs/reviews/phase-1b-implementation.md) for limits and outstanding verification.

The default `demo` profile includes the financial workspace and synthetic CSV preview. The `import` profile uses a separate Neo4j Community instance and volume. Without a configured synthetic token, it denies all requests.

Set dedicated `IMPORT_NEO4J_PASSWORD` and `IMPORT_DATASTORE_ID` values. Start only the database, then provision its marker with role `import` and its own UUID. Use `docker compose -p fraudgraph-import -f docker-compose.import.yml exec import-db cypher-shell -u neo4j` for the operator step. Start the API after provisioning.

```bash
docker compose -p fraudgraph-import -f docker-compose.import.yml up -d --wait import-db
docker compose -p fraudgraph-import -f docker-compose.import.yml up --build
```

The import database has no published ports. The API binds to loopback on port 8081 by default. Keep the import Compose file separate from the demo file. Neither setup is approved to receive customer data.

## API Reference

| Method | Path | Purpose |
| --- | --- | --- |
| `GET` | `/api/dashboard/summary` | Dashboard metrics and typology counts |
| `GET` | `/api/alerts` | Prioritized alert queue |
| `GET` | `/api/alerts/{alertId}` | Alert detail with timeline, entities, graph, and actions |
| `GET` | `/api/search?q=acct` | Search graph entities |
| `GET` | `/api/graph/entity/{entityId}/neighborhood?depth=2` | Graph neighborhood |
| `GET` | `/api/detections` | Current suspicious pattern detections |
| `POST` | `/api/detections/run` | Run detection pass |
| `POST` | `/api/cases` | Create investigation case |
| `PATCH` | `/api/cases/{caseId}/status` | Update case status |
| `GET` | `/api/hypergraph/cases/{caseId}` | Event-centric hypergraph for an investigation case |
| `GET` | `/api/hypergraph/entities/{entityId}/neighborhood` | Hypergraph neighborhood for an entity |
| `GET` | `/api/hypergraph/events/{eventId}` | Single event hyperedge and participants |
| `GET` | `/api/hypergraph/patterns/suspicious-clusters` | Hypergraph suspicious cluster detections |

Example case request:

```json
{
  "title": "Coordinated mule review",
  "alertIds": ["alert-001", "alert-002"],
  "recommendedActions": ["Freeze outbound transfers", "Review shared device history"]
}
```

## Example Cypher Queries

Shared devices:

```cypher
MATCH (device:Device)<-[:LOGGED_IN_FROM]-(account:Account)
WITH device, collect(account) AS accounts
WHERE size(accounts) >= 3
RETURN device, accounts
ORDER BY size(accounts) DESC;
```

Circular transfers:

```cypher
MATCH (a1:Account)-[:INITIATED]->(:Transaction)-[:TRANSFERRED_TO]->(a2:Account)
      -[:INITIATED]->(:Transaction)-[:TRANSFERRED_TO]->(a3:Account)
      -[:INITIATED]->(:Transaction)-[:TRANSFERRED_TO]->(a1)
WHERE a1.id < a2.id AND a2.id < a3.id
RETURN a1, a2, a3;
```

Connected accounts within 2 hops:

```cypher
MATCH (suspicious)
WHERE coalesce(suspicious.previouslySuspicious, false) = true
   OR coalesce(suspicious.riskScore, 0) >= 85
MATCH path=(suspicious)-[*1..2]-(account:Account)
RETURN account, collect(DISTINCT suspicious.id) AS suspiciousIds, count(path) AS pathCount;
```

## Suspicious Patterns Detected

- Shared device cluster: multiple accounts authenticate from the same device and IP address.
- Circular money movement: funds travel through several accounts and return to the origin account.
- Merchant concentration: one merchant receives unusually high transaction volume from many accounts.
- Threshold structuring: wire amounts sit just below a common reporting threshold.
- Suspicious proximity: an account is within two graph hops of a previously suspicious entity.
- Transaction clusters: flagged transactions share infrastructure, merchants, or account neighborhoods.
- Hypergraph shared device pattern: multiple accounts participate in payment events through one device.
- Hypergraph merchant burst pattern: unrelated accounts participate in payment events with the same merchant.
- Hypergraph multi-entity similarity pattern: events share several participants such as device, IP, merchant, or card.

## Testing

Backend:

```bash
gradle :backend:test
gradle :backend:neo4jIntegrationTest --no-daemon
```

Frontend:

```bash
cd frontend
npm install
npm test
```

Suggested walkthrough:

- Start `docker compose up --build`.
- Open the dashboard, then [Alerts](http://localhost:5173/alerts). Open **Shared device mule cluster** and inspect the transaction timeline and related entities. **Create case** writes only to the synthetic demo store.
- In Search, query `acct`. Use a result in Graph Explorer to inspect neighboring entities, then open Hypergraph and load `case-seed-001` to compare event participants.
- A browser walkthrough and the API smoke have different coverage. See [testing](docs/testing.md) for the mandatory gates.

## Screenshots

![FraudGraph synthetic dashboard](docs/assets/screenshots/dashboard.png)

[Alert queue](docs/assets/screenshots/alerts.png) · [Investigation detail](docs/assets/screenshots/investigation.png) · [Graph explorer](docs/assets/screenshots/graph.png) · [Hypergraph explorer](docs/assets/screenshots/hypergraph.png) · [Entity search](docs/assets/screenshots/search.png)

These are real 1440 × 1000 browser captures of the synthetic demo.

## Limitations and Maintenance

The project is maintained as a portfolio, not a product roadmap. Priorities are reproducible local setup, security updates and serious demo defects. Imported-data search, analyst authentication, production deployment and customer intake are outside the scope. See the [maintenance policy](docs/portfolio/maintenance-policy.md) and [technical debt register](docs/technical-debt-report.md). No repository-wide license was found at the reviewed baseline; confirm publication and reuse rights before distribution.

## Architecture Documentation

For current status, see the [milestone ledger](docs/mvp-status.md) and [architecture](docs/target-architecture.md). The [roadmap](docs/mvp-roadmap.md) preserves the original sequence, including deferred Phase 1C. ADRs cover [hypergraph projection](docs/adr/0001-hypergraph-layer-over-neo4j.md), [physical isolation](docs/adr/0002-dataset-isolation.md), [evidence identity](docs/adr/0003-versioned-evidence.md), [publication](docs/adr/0004-import-publication.md), and [deferred evidence queries](docs/adr/0005-bounded-evidence-queries.md).

The original architecture assessment, technical debt report and PR roadmap below describe the demo-era baseline.

- [Architecture assessment](docs/architecture-assessment.md)
- [Hypergraph investigation model](docs/hypergraph.md)
- [ADR 0001: Event-centric hypergraph layer over Neo4j](docs/adr/0001-hypergraph-layer-over-neo4j.md)
- [Pull request roadmap](docs/pr-roadmap.md)
- [Technical debt report](docs/technical-debt-report.md)
- [Security notes](docs/security.md)
- [Testing strategy](docs/testing.md)
- [CI/CD](docs/ci-cd.md)
