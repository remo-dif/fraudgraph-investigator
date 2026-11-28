"""Verify the mandatory suite ran without skips or failures."""
from pathlib import Path
import xml.etree.ElementTree as ET


results = Path("backend/build/test-results/neo4jIntegrationTest")
reports = list(results.glob("TEST-*DatasetFoundationIntegrationTest.xml"))
if len(reports) != 1:
    raise SystemExit("Missing mandatory Neo4j integration results")
suite = ET.parse(reports[0]).getroot()
required = {
    "verifiesPhysicalIsolationAndScopedPersistence",
    "rejectsAmbiguousProfilesAndMissingImportSettings",
    "serializesPublicationAndRevocationInBothOrders",
    "verifiesSyntheticPublicationAndHttpAdmission",
    "holdsReceiptThroughConnectorFlush",
    "releasesReceiptAfterConnectorFlushFailure",
}
cases = suite.findall("testcase")
if (
    int(suite.attrib["tests"]) != len(cases)
    or not required.issubset({case.attrib["name"].split("(", 1)[0] for case in cases})
    or any(int(suite.attrib[key]) for key in ("skipped", "failures", "errors"))
):
    raise SystemExit("Mandatory Neo4j cases missing, skipped or failing")
print(f"Verified {len(cases)} mandatory Neo4j integration cases")
