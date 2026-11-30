# Demo Video Script

Target length: 2 minutes 30 seconds. This is a recording plan, not a recorded video. Use the verified synthetic fixture and do not show terminals containing credentials.

| Time | Screen | Narration |
| --- | --- | --- |
| 0:00–0:20 | Dashboard | “FraudGraph is a synthetic investigation workspace. These counts and detected typologies come from a seeded Neo4j graph, not a mock response.” |
| 0:20–0:48 | Alerts → **Circular transfer loop** | “The queue shows severity and state. Opening the circular transfer alert brings up the risk reasons, the underlying transaction and its related entities.” |
| 0:48–1:12 | Graph Explorer, `acct-003` | “The neighborhood shows ordinary pairwise connections: this account initiated transfers and used a device. Different edge types answer different investigative questions.” |
| 1:12–1:38 | Hypergraph Explorer, `case-seed-001` | “Here the event ties multiple participants together. The visual event node represents a projected hyperedge over Neo4j; we do not run a second database.” |
| 1:38–2:10 | Architecture diagram and testing summary | “Synthetic intake uses the same Java artifact in an isolated profile. Versioned publication preserves provenance, while tests exercise contention, rollback and deletion against real Neo4j.” |
| 2:10–2:30 | Limitations and project status | “The measured margins apply to one synthetic workload. The demo does not search imported datasets, and neither environment is approved for real data or production deployment.” |
