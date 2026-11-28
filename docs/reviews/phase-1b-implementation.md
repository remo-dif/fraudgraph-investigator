# Phase 1B Implementation Record

Branch `feature/phase-1b-dataset-import`, based on PR #27 merge `0fa8fc4eec990df9190eac063255d999bf1712ee`. Phase 1B remains in progress. No customer data may be used.

## Increment

1. Reuse the canonical normalization parser with an allowlisted template, configured row cap, full accepted-row provenance and a redacted SHA-256 validation response.
2. Create server-assigned dataset IDs under a server-derived actor. Revalidate bytes and mapping/contract identity on publication. Use one transaction over an owner-checked dataset lock to publish immutable versions and their unique attempt keys.
3. Revoke under the same lock. Commit the DELETING state before scoped cleanup and retain an owner-bound DELETED tombstone. Retry resumes cleanup. One HTTP operation is admitted at a time per development process.

`CanonicalDataset.java`, `DatasetImport.java`, `DatasetImportController.java` and `PreviewSecurity.java` implement this increment. `DatasetFoundation.java` uses its existing exact signature and backing index validation for four additional graph identities and one attempt identity. Imported typed identifier edges represent observations. Shared identifiers do not merge accounts.

## Limits and scope decision

The development endpoint accepts raw CSV only and disables multipart in the import profile. This deviates from the requested multipart transport and removes multipart spool storage from this deployment. The demo preview remains multipart. The import limits are provisional: 64 KiB per body, 100 logical data records, canonical headers only, 256 characters per mapped scalar, ten versions per dataset, one admitted HTTP operation and a ten-second Neo4j transaction deadline. The byte cap bounds parser allocation before individual field validation. Neo4j retries transient managed transactions with a two-second retry window; that window is not an end-to-end deadline.

The synthetic token is opt-in, derives a single fixed server-side actor, and does not constitute a production identity provider. Import and demo datasets stay on separate instances. Data already delivered to clients, storage media and backups are outside the deletion guarantee. Retention and restore filtering are pilot gates.

## Verification and outstanding work

The contention remediation uses a dedicated dataset write-lock property and reads the lifecycle in a separate statement after acquiring the lock. The first coordinated test failed in the revoke-first ordering before this correction. The named `serializesPublicationAndRevocationInBothOrders()` test now observes the competing transaction blocked in Neo4j, checks both orders and rejects publication after revocation. It also injects a failure before cleanup commit, verifies that the graph rolls back while the dataset remains DELETING, then retries cleanup and checks the tombstone and absence of relationships. A separate dataset retains its account-to-event path through both races. The XML verifier requires the new case. The backend suite and all three required Neo4j cases passed locally in 1m 39s using Gradle 8.14.3/JDK 21 and Docker-backed Neo4j. HTTP response-completion semantics remain a separate acceptance gate.

The first review remediation disables form and multipart parsing on the import profile and separates CSV admission from dataset creation and revocation. Tomcat bounds worker and connection counts and applies a two-second upload idle timeout. The controller checks a five-second body budget between reads, with up to one final idle read interval. These are development limits. Slow headers and end-to-end response deadlines still require ingress controls before a pilot. Import-scoped MVC errors return stable codes without exception messages. The independent review is preserved in [phase-1b-review.md](phase-1b-review.md).

The local backend suite, both Neo4j integration cases and XML verifier passed on the remediation working tree (1m 33s in the Gradle 8.14.3/JDK 21 container). The embedded HTTP test verifies 415 for multipart, 429 during an admitted stalled CSV upload, 204 for deletion during that upload, bounded connection termination and 404 on the subsequent validation. The test does not guarantee a specific HTTP status from the connector on incomplete traffic. Both Compose models validated.

The mandatory suite retains Phase 1A startup, schema and scope checks and adds synthetic publication, provenance, concurrent retries, correction, deletion, and embedded HTTP assertions. Run locally in Gradle 8.14.3/JDK 21 with Docker available:

```bash
gradle :backend:clean :backend:test :backend:neo4jIntegrationTest --no-daemon --no-build-cache --rerun-tasks
python3 scripts/verify-neo4j-results.py
docker compose config --quiet
docker compose -f docker-compose.import.yml config --quiet
git diff --check
```

Both Compose configurations validated with a synthetic import password. The first Gradle run failed on an overly narrow Java map type in the new test; it was corrected before rerunning.

Follow-up verification in the Gradle 8.14.3/JDK 21 Docker runner: `gradle :backend:test :backend:neo4jIntegrationTest --no-daemon` and `python3 scripts/verify-neo4j-results.py` passed, including both mandatory integration cases. A temporary constraint forced publication rollback after writes had begun. The test observed only the pre-existing dataset and no scoped relationships, then published successfully on retry. A seeded DELETING state modeled interrupted cleanup and verified revocation, retry and tombstone-only state. An embedded HTTP test confirmed invalid timestamps return 422 without returning uploaded values.

## Receipt, audit and synthetic budget

Validation and publication acquire a process-local receipt permit after reading the CSV. Deletion shares the permit, returns 429 when busy and otherwise revokes without waiting for an upload body. The permit is held through synchronous MVC serialization and servlet flush. Requests that fail in MVC log one event with a server-generated request ID and status only. No body, bearer credential, URI, digest or exception text is recorded by this audit. Connector and security-filter rejections may be outside MVC.

Dataset creation serializes quota accounting against the verified datastore marker and caps the combined count at 100 datasets/tombstones. Tombstones consume quota until the synthetic datastore is reprovisioned. Keep one API process for this development profile. Raw CSV is the synthetic import transport. Multipart spool and part-count controls are replaced by rejecting multipart in import; the demo still accepts its existing multipart preview.

The deterministic capacity fixture lives in `DatasetFoundationIntegrationTest.java`. It includes all 13 observed fields, ten repeating accounts and up to 90 rows sharing one device. The local Docker Engine 29.8.1 reports 20 CPUs and 16,572,067,840 bytes. Gradle 8.14.3/JDK 21 uses its default heap and Testcontainers runs Neo4j Community 5.26 with image defaults. The fixture measures cumulative validation and publication wall time plus stored node/edge counts. It excludes startup and cleanup.

| Rows per version | Versions | Bytes per upload | Total time | Approx. rows/sec | Nodes | Edges |
| ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| 10 | 1 | 1,372 | 443 ms | 23 | 158 | 191 |
| 50 | 1 | 6,332 | 607 ms | 82 | 718 | 951 |
| 100 | 10 | 63,542 | 2,526 ms | 396 | 14,055 | 19,010 |

The dense fixture varied the device, network and beneficiary field lengths without exceeding the canonical field cap. Neo4j's allocated `/data` disk usage increased from 528,424 to 529,640 KiB across the whole measurement including cleanup. The Java worker observed 67,346,344 bytes of used heap after the fixture. The container did not expose `memory.peak`. Neither sample establishes peak aggregate memory. The raw CSV handler creates no application spool files.

The final working-tree run of `gradle :backend:test :backend:neo4jIntegrationTest --no-daemon` passed, and `python3 scripts/verify-neo4j-results.py` found four required passing cases. A real HTTP case checked the request ID and captured the sanitized failure log without either source sentinel. These are single-run local timings, not load-test percentiles.

Both development images built with `docker compose -p phase1b-verification build backend frontend`. The temporary demo backend passed `python scripts/demo-smoke.py http://127.0.0.1:18080` with eight nodes and two hyperedges. Trivy 0.71.1 scanned each image with `image --image-src docker --scanners vuln --severity HIGH,CRITICAL`. The first backend attempt timed out downloading the Java database at 180s. A 420s retry completed and reported 15 Java findings (7 High and 8 Critical), including Jackson and Netty findings. Frontend scanning also reported findings in that severity filter, including the bundled Go-based tooling. The scan exit code is informational. Findings require triage before a merge-readiness decision.

Remaining acceptance evidence includes hosted checks on the final SHA (no open Phase 1B PR was found), independent review of the raw-CSV decision and receipt behavior, security finding triage, and aggregate peak memory under load. The caps stay provisional. Phase 1C and customer-data intake remain closed.

## Verifica finale Phase 1B

Checkout iniziale pulito sul branch `feature/phase-1b-dataset-import`, HEAD `a6cb36ebe905c779109c708fc4ba493c77f66bad`. Rispetto al follow-up su `c7b9933` erano già presenti il report storico e `ImportReceiptBoundaryTest.java`. Entrambi sono stati preservati. Le modifiche di questa verifica restano locali e non committate.

### Ricevuta HTTP, revoca e capacità sintetica

- Due nuovi casi nominati usano Tomcat embedded su porta casuale, il profilo import con Spring Security reale, Neo4j Community e un filtro registrato soltanto nel test. Il filtro trattiene il flush della pubblicazione selezionata. Durante lo stallo il test richiede DELETE 429 e verifica lo stato ACTIVE con una versione pubblicata. Dopo il rilascio richiede DELETE 204, tombstone senza grafo e una validazione 404 senza ricevuta. Il secondo caso inietta IOException e attende l'uscita dal filtro prima di verificare recupero e cleanup. Il verificatore XML richiede entrambi i nomi. Il confine verificato termina al connector locale su un singolo processo.
- La prova Neo4j riusa il fixture denso da 100 righe e circa 63,5 kB per versione. Nei due ordini di contesa il dataset ha nove versioni iniziali e la pubblicazione concorrente tenta la decima. Il test osserva il lock bloccato, verifica tombstone e assenza di residui, poi verifica il grafo di controllo dopo un rollback iniettato e misura il cleanup ripetuto. La prova quota parte da 99 root e verifica un solo successo fra due creazioni concorrenti, 100 root e rifiuto anche dopo la creazione di una tombstone.
- Ambiente locale Docker Desktop 29.8.1, Linux, 20 CPU e 16.572.067.840 byte per il motore. Gradle 8.14.3/JDK 21, immagine `sha256:21bd311ed01360c189b8870c6b6e988199ff10f72d445d02fb39d3cff9da91d7`. Il worker di test con API embedded usa heap massimo 512 MiB dentro un runner condiviso da 2 GiB. Neo4j Community 5.26, immagine `sha256:c5fd91e41d44858ea678813fd53f8e60602e771a7656c502385247ffbcb0aec0`, limite 768 MiB, heap 256 MiB e page cache 128 MiB. Il sampler osserva RSS dei processi e spazio allocato in `/data` prima, durante e dopo la prova, con 500 ms fra la fine di un campione e l'inizio del successivo. RSS e campioni periodici non equivalgono al picco aggregato cgroup.

### Scansioni e decisioni

Build baseline da `git archive` di `a6cb36ebe905c779109c708fc4ba493c77f66bad`, con label OCI di revisione. Identificatori delle immagini locali:

- Backend `sha256:71b83628c895c0659f2ec64997ba4ecb86c389ccd678ee6db92372ef203e1e48`.
- Frontend `sha256:92d222011390027e3d00636e8d3ed8e847c3b5e672c4d61cffa9d65d5ed97ba1`.

Trivy 0.71.1, `image --image-src docker --scanners vuln --severity HIGH,CRITICAL --timeout 420s --no-progress --format json`, senza esclusione dei finding senza fix. Entrambe le scansioni baseline sono terminate con successo. Backend 8 Critical e 7 High. Frontend 5 Critical e 44 High. Report `backend.json`, `frontend.json` e inventario per advisory `disposizioni.csv` in `build/phase-1b-verification/a6cb36ebe905/` (artefatti locali ignorati da Git). Il CSV registra componente, versione, fix riportato, applicabilità preliminare e decisione. Un match scanner non dimostra raggiungibilità.

Aggiornamenti mirati del working tree: Jackson BOM 2.21.7, Netty 4.1.137.Final e Tomcat 10.1.59. Nessun upgrade Spring 7 o cambio di major della toolchain frontend è stato assunto compatibile. I finding Spring MVC e frontend richiedono ancora verifica di applicabilità e una correzione oppure un'eccezione esplicita. Nessuna eccezione è stata approvata. [Jackson 2.21.7](https://github.com/FasterXML/jackson/wiki/Jackson-Release-2.21.7) · [Apache Tomcat 10 security](https://tomcat.apache.org/security-10.html)

GitHub non ha restituito check run per `a6cb36e`. Il candidato locale non ha uno SHA proprio. Scansioni exact-SHA e CI hosted del candidato finale restano da eseguire dopo che sarà committato con autorizzazione. Nessun dato cliente, commit, push, merge, deploy o modifica alle regole GitHub.

**NO-GO** finché mancano verifiche obbligatorie e disposizioni approvate per i finding residui. Le misure sono specifiche del fixture sintetico e non stabiliscono capacità di produzione.
