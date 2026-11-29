"""Sample a disposable synthetic import Compose stack with explicit memory limits."""
import argparse
from base64 import b64encode
from contextlib import contextmanager
from concurrent.futures import ThreadPoolExecutor
import json
import os
import re
import subprocess
import threading
import time
from urllib.request import Request, urlopen
from urllib.error import HTTPError


def dense_csv(revision):
    # Mirrors the 100-record denseCsv fixture in DatasetFoundationIntegrationTest.
    header = ("account_id,event_id,event_type,timestamp,campaign_id,device_id,ip_token,"
              "beneficiary_id,reward_amount,payout_amount,currency,status,fraud_flag\n")
    rows = [
        f"account-{i % 10},event-{i},REWARD,2026-01-01T00:00:00Z,campaign,"
        f"device-{0 if i < 90 else i}{'d' * 180},shared-network{'n' * 170},"
        f"beneficiary-{revision}{'b' * 160},1.00,2.00,EUR,COMPLETED,false\n"
        for i in range(100)
    ]
    body = (header + "".join(rows)).encode()
    assert len(body) == 63_542
    return body


def docker(*args):
    return subprocess.check_output(["docker", *args], text=True, timeout=20).strip()


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("project")
    parser.add_argument("--url", default="http://127.0.0.1:18081")
    parser.add_argument("--db-url", default="http://127.0.0.1:17475")
    args = parser.parse_args()
    if not re.fullmatch(r"phase1b-capacity(?:-[a-z0-9]+)?", args.project):
        parser.error("use a dedicated phase1b-capacity project")
    for url in (args.url, args.db_url):
        if not re.fullmatch(r"http://127\.0\.0\.1:\d+", url):
            parser.error("capacity services must use explicit loopback URLs")
    compose = ["compose", "-p", args.project, "-f", "docker-compose.import.yml",
               "-f", "scripts/phase-1b-capacity.compose.yml"]
    api, db = [docker(*compose, "ps", "-q", name) for name in ("import-api", "import-db")]
    containers = [api, db]
    info = json.loads(docker("inspect", *containers))
    neo4j_mib = int(os.environ.get("CAPACITY_NEO4J_MEMORY_MIB", "1536"))
    if neo4j_mib not in (768, 1024, 1536, 2048):
        parser.error("use one of the approved measurement budgets")
    assert [item["HostConfig"]["Memory"] for item in info] == [512 * 1024**2, neo4j_mib * 1024**2]
    assert all(item["HostConfig"]["NanoCpus"] == 2_000_000_000 for item in info)
    token = os.environ["FRAUDGRAPH_SYNTHETIC_IMPORT_TOKEN"]
    db_auth = "Basic " + b64encode(("neo4j:" + os.environ["IMPORT_NEO4J_PASSWORD"]).encode()).decode()
    tx_path = args.db_url + "/db/neo4j/tx"

    def call(method, path, body=None, headers=None):
        request = Request(args.url + "/api/datasets" + path, data=body, method=method,
                          headers={"Authorization": f"Bearer {token}", **(headers or {})})
        with urlopen(request, timeout=20) as response:
            return json.load(response) if response.status != 204 else None

    def cypher(url, statement=None, parameters=None, method="POST"):
        data = None if method == "DELETE" else json.dumps({"statements": [
            {"statement": statement, "parameters": parameters or {}}
        ]}).encode()
        request = Request(url, data=data, method=method, headers={
            "Authorization": db_auth, "Content-Type": "application/json"})
        with urlopen(request, timeout=10) as response:
            result = json.load(response)
            if result.get("errors"):
                raise RuntimeError(result["errors"])
            return response.headers.get("Location"), [
                row["row"] for item in result.get("results", []) for row in item["data"]]

    def query(statement, **parameters):
        return cypher(tx_path + "/commit", statement, parameters)[1]

    if query("MATCH (n) WHERE NOT n:FraudGraphDatastoreIdentity RETURN count(n)") != [[0]]:
        raise RuntimeError("capacity run requires a fresh synthetic datastore")

    def memory_events(container):
        raw = docker("exec", container, "sh", "-ec",
                     "if [ -r /sys/fs/cgroup/memory.events ]; then cat /sys/fs/cgroup/memory.events; "
                     "else printf 'failcnt '; cat /sys/fs/cgroup/memory/memory.failcnt; "
                     "awk '/^oom_kill / {print}' /sys/fs/cgroup/memory/memory.oom_control; fi")
        return {name: int(value) for name, value in (line.split() for line in raw.splitlines())}

    def kernel_peak(container):
        return int(docker("exec", container, "sh", "-ec",
                          "cat /sys/fs/cgroup/memory.peak 2>/dev/null || "
                          "cat /sys/fs/cgroup/memory/memory.max_usage_in_bytes"))

    @contextmanager
    def hold_root(dataset):
        location, rows = cypher(tx_path, """
            MATCH (d:Dataset {datasetId:$id})
            SET d.capacityFixtureLock = true RETURN d.datasetId
            """, {"id": dataset[1:]})
        transaction_id = re.fullmatch(r".*/tx/(\d+)", location or "")
        if not transaction_id:
            raise RuntimeError("missing synthetic lock transaction")
        try:
            if rows != [[dataset[1:]]]:
                raise RuntimeError("synthetic fixture root not found")
            yield
        finally:
            cypher(tx_path + "/" + transaction_id[1], method="DELETE")

    def expected_status(status, method, path, body=None, headers=None):
        try:
            call(method, path, body, headers)
        except HTTPError as failure:
            if failure.code == status:
                return
            raise
        raise AssertionError(f"expected HTTP {status} for {method}")

    def prepare(dataset, body):
        headers = {"Content-Type": "text/csv"}
        receipt = call("POST", dataset + "/validation", body, headers)
        return {
            **headers, "X-Source-Namespace": "synthetic",
            "X-Content-Sha256": receipt["validation"]["digest"],
            "X-Mapping-Sha256": receipt["mappingDigest"],
            "X-Contract-Version": receipt["contractVersion"],
        }

    def assert_tombstone(dataset):
        assert query("MATCH (n {datasetId:$id}) RETURN labels(n), n.lifecycleState",
                     id=dataset[1:]) == [[["Dataset"], "DELETED"]]
        assert query("MATCH ()-[r {datasetId:$id}]->() RETURN count(r)", id=dataset[1:]) == [[0]]

    samples = []
    errors = []
    stop = threading.Event()
    ready = threading.Event()
    sampled = threading.Condition()
    phase = "startup"

    def sample():
        try:
            while not stop.is_set():
                label = phase
                usage = []
                for container in containers:
                    current = docker("exec", container, "sh", "-ec",
                                     "cat /sys/fs/cgroup/memory.current 2>/dev/null || "
                                     "cat /sys/fs/cgroup/memory/memory.usage_in_bytes")
                    usage.append(int(current))
                disk = int(docker("exec", db, "du", "-sk", "/data").split()[0])
                with sampled:
                    samples.append({"phase": label, "bytes": usage, "disk_kib": disk, "monotonic": time.monotonic()})
                    sampled.notify_all()
                ready.set()
                stop.wait(0.2)
        except Exception as failure:
            errors.append(failure)
            ready.set()

    worker = threading.Thread(target=sample)
    before_events = [memory_events(container) for container in containers]
    disk_before = int(docker("exec", db, "du", "-sk", "/data").split()[0])
    worker.start()
    timings = []
    try:
        if not ready.wait(25) or errors:
            raise RuntimeError("Container sampling unavailable")
        control = "/" + call("POST", "")["datasetId"]
        control_body = b"account_id,event_id,event_type,timestamp\na,control,ACTIVITY,2026-01-01T00:00:00Z\n"
        call("POST", control + "/versions", control_body, prepare(control, control_body))
        for trial in range(3):
            for publish_first in (True, False):
                label = "publish-first" if publish_first else "revoke-first"
                phase = f"{trial + 1}:{label}:preload"
                dataset = "/" + call("POST", "")["datasetId"]
                started = time.monotonic()
                for revision in range(9):
                    body = dense_csv(revision)
                    call("POST", dataset + "/versions", body, prepare(dataset, body))
                preload_ms = round((time.monotonic() - started) * 1000)
                body = dense_csv(9)
                headers = prepare(dataset, body)
                phase = f"{trial + 1}:{label}:contention"
                with ThreadPoolExecutor(max_workers=1) as executor:
                    with hold_root(dataset):
                        started = time.monotonic()
                        primary = (executor.submit(call, "POST", dataset + "/versions", body, headers)
                                   if publish_first else executor.submit(call, "DELETE", dataset))
                        deadline = started + 5
                        while time.monotonic() < deadline:
                            blocked = query("""
                                SHOW TRANSACTIONS YIELD status, currentQuery, parameters
                                WHERE status STARTS WITH 'Blocked' AND parameters.dataset = $id
                                  AND currentQuery CONTAINS 'SET d.lifecycleLock'
                                RETURN count(*)
                                """, id=dataset[1:])
                            if blocked == [[1]]:
                                break
                            if primary.done():
                                primary.result()
                                raise AssertionError("primary operation did not contend for the database lock")
                            time.sleep(0.05)
                        else:
                            raise AssertionError("database lock wait was not observed")
                        wait_ms = round((time.monotonic() - started) * 1000)
                        if publish_first:
                            expected_status(429, "DELETE", dataset)
                        else:
                            expected_status(429, "POST", dataset + "/versions", body, headers)
                        observed = time.monotonic()
                        with sampled:
                            if not sampled.wait_for(lambda: any(
                                row["phase"] == phase and row["monotonic"] >= observed for row in samples
                            ), timeout=2):
                                raise AssertionError("no memory sample while the database lock was held")
                    released = time.monotonic()
                    primary.result(timeout=15)
                    primary_finish_ms = round((time.monotonic() - released) * 1000)
                phase = f"{trial + 1}:{label}:cleanup"
                cleanup = time.monotonic()
                if publish_first:
                    assert query("MATCH (v:DatasetVersion {datasetId:$id}) RETURN count(v)",
                                 id=dataset[1:]) == [[10]]
                    call("DELETE", dataset)
                    cleanup_ms = round((time.monotonic() - cleanup) * 1000)
                else:
                    cleanup_ms = None  # DELETE already completed in primary_finish_ms.
                    expected_status(404, "POST", dataset + "/versions", body, headers)
                assert_tombstone(dataset)
                timings.append({"trial": trial + 1, "order": label, "preload_ms": preload_ms,
                                "lock_observation_ms": wait_ms, "primary_after_release_ms": primary_finish_ms,
                                "cleanup_ms": cleanup_ms})
            phase = f"{trial + 1}:rollback"
            dataset = "/" + call("POST", "")["datasetId"]
            body = dense_csv(0)
            headers = prepare(dataset, body)
            query("CREATE CONSTRAINT capacity_fixture_rollback FOR (e:Event) REQUIRE e.fraudFlag IS UNIQUE")
            try:
                started = time.monotonic()
                expected_status(503, "POST", dataset + "/versions", body, headers)
                failed_ms = round((time.monotonic() - started) * 1000)
                assert query("MATCH (n {datasetId:$id}) RETURN labels(n), n.lifecycleState",
                             id=dataset[1:]) == [[["Dataset"], "ACTIVE"]]
                assert query("MATCH ()-[r {datasetId:$id}]->() RETURN count(r)", id=dataset[1:]) == [[0]]
            finally:
                query("DROP CONSTRAINT capacity_fixture_rollback")
            phase = f"{trial + 1}:rollback-retry-cleanup"
            call("POST", dataset + "/versions", body, headers)
            cleanup = time.monotonic()
            call("DELETE", dataset)
            timings.append({"trial": trial + 1, "failed_publish_with_rollback_ms": failed_ms,
                            "cleanup_after_retry_ms": round((time.monotonic() - cleanup) * 1000)})
            assert_tombstone(dataset)
            assert query("""
                MATCH (:Dataset {datasetId:$id,lifecycleState:'ACTIVE'})-[:HAS_VERSION]->
                  (:DatasetVersion)-[:CONTAINS_EVENT]->(e:Event) RETURN e.externalEventId
                """, id=control[1:]) == [["control"]]
    finally:
        stop.set()
        worker.join()
    if errors or not samples:
        raise RuntimeError("Incomplete container sampling")
    after = json.loads(docker("inspect", *containers))
    disk_after = int(docker("exec", db, "du", "-sk", "/data").split()[0])
    limits = [item["HostConfig"]["Memory"] for item in info]
    peaks = [max(row["bytes"][i] for row in samples) for i in range(2)]
    after_events = [memory_events(container) for container in containers]
    print(json.dumps({
        "images": [item["Image"] for item in info],
        "limits_bytes": limits,
        "sample_count": len(samples),
        "largest_sample_gap_ms": round(max(
            (later["monotonic"] - earlier["monotonic"] for earlier, later in zip(samples, samples[1:])), default=0) * 1000),
        "sampled_cgroup_max_bytes": peaks,
        "kernel_container_lifetime_peak_bytes": [kernel_peak(container) for container in containers],
        "sampled_paired_max_bytes": max(sum(row["bytes"]) for row in samples),
        "cgroup_version": [2 if "max" in events else 1 for events in after_events],
        "sampled_headroom_bytes": [limit - peak for limit, peak in zip(limits, peaks)],
        "memory_events_delta": [
            {name: value - before.get(name, 0) for name, value in after.items()}
            for before, after in zip(before_events, after_events)
        ],
        "sampled_disk_max_kib": max(row["disk_kib"] for row in samples),
        "samples": samples,
        "oom_killed": [item["State"]["OOMKilled"] for item in after],
        "restart_counts": [item["RestartCount"] for item in after],
        "disk_before_after_kib": [disk_before, disk_after],
        "timings": timings,
    }, indent=2))


if __name__ == "__main__":
    main()
