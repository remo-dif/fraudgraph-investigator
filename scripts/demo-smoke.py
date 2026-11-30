"""Wait for ready, then assert seeded data through the public demo API."""
import json
import sys
import time
from urllib.request import urlopen


base = sys.argv[1] if len(sys.argv) > 1 else "http://localhost:8080"


def read(path):
    with urlopen(base + path, timeout=5) as response:
        return json.load(response)


for _ in range(36):
    try:
        if read("/actuator/health/readiness")["status"] == "UP":
            break
    except OSError:
        pass
    time.sleep(5)
else:
    raise SystemExit("Demo API never became ready")

dashboard = read("/api/dashboard/summary")
alerts = read("/api/alerts")
seeded_alerts = {f"alert-{sequence:03d}" for sequence in range(1, 6)}
if not seeded_alerts.issubset({alert["id"] for alert in alerts}):
    raise SystemExit("Missing seeded alerts in the queue")
for alert_id in sorted(seeded_alerts):
    detail = read(f"/api/alerts/{alert_id}")
    if detail["id"] != alert_id or not detail["timeline"]:
        raise SystemExit(f"Missing seeded investigation timeline for {alert_id}")
    event_id = f"alert-event-{alert_id}"
    event_graph = read(f"/api/hypergraph/events/{event_id}")
    if not any(edge["id"] == event_id and alert_id in edge["connectedNodeIds"]
               for edge in event_graph["hyperedges"]):
        raise SystemExit(f"Missing seeded hypergraph evidence for {alert_id}")
graph = read("/api/hypergraph/cases/case-seed-001")
if not graph["nodes"] or not graph["hyperedges"]:
    raise SystemExit("Missing seeded case graph")
if not any(edge["id"].startswith("payment-event-") for edge in graph["hyperedges"]):
    raise SystemExit("Missing seeded payment evidence")
if not dashboard["patternSummaries"] or dashboard["openAlerts"] < 1 or dashboard["activeCases"] < 1:
    raise SystemExit("Missing seeded dashboard evidence")
print(f"Demo fixture verified: {len(graph['nodes'])} nodes, {len(graph['hyperedges'])} hyperedges")
