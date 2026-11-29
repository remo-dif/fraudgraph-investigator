# Phase 1B Implementation Record

### Synthetic capacity budget selection

The 768 MiB baseline is rejected. The two preserved runs had 0.60/0.93 MiB of sampled Neo4j headroom, and the second recorded 32,722 cgroup v1 `memory.failcnt` increments. That counter records memory limit hits. It does not count failed HTTP requests or OOM kills.

Starting from `cc9133b` with the existing local verification changes preserved, four runs used independent, freshly marked Compose datastores. The unchanged deterministic scenario used 100 records, 63,542 bytes per upload, ten versions and skewed shared identifiers. Both lock orders, failed publication rollback, interrupted cleanup recovery, tombstones, quota and unrelated-dataset preservation remained in the existing verification scope. The separate integration suite retains the quota and concurrent-equivalent assertions. API limit and JVM settings stayed at 512 MiB and 128/256 MiB; Neo4j heap stayed 256 MiB and page cache 128 MiB. Each container had two CPUs. Docker Engine 29.8.1 reported 20 CPUs, 16,572,063,744 bytes and cgroup v1 via cgroupfs.

| Neo4j cap | Samples | API sampled max | Neo4j sampled max / kernel lifetime peak | Neo4j kernel headroom | Largest paired sum | Neo4j failcnt delta |
| ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| 1,024 MiB | 61 | 327.46 MiB | 1,023.34 / 1,024.00 MiB | 0% | 1,349.97 MiB | 10,909 |
| 1,536 MiB | 61 | 235.85 MiB | 1,157.38 / 1,197.77 MiB | 22.02% | 1,391.16 MiB | 0 |
| 1,536 MiB | 57 | 236.58 MiB | 1,120.47 / 1,157.02 MiB | 24.67% | 1,351.30 MiB | 0 |
| 1,536 MiB | 58 | 241.52 MiB | 1,122.21 / 1,137.34 MiB | 25.95% | 1,354.06 MiB | 0 |

All runs observed zero `oom_kill` increments, container OOM kills and restarts. API `failcnt` stayed zero. The cgroup v1 host has no independent cgroup v2 `oom` event counter. Its zero `failcnt` and `oom_kill` evidence requires maintainer acceptance for the proposed criterion, or a repeat on v2. Kernel peaks include startup and are per container. Samples pair consecutive reads of each container, at up to 547 ms between pairs on the selected budget. No common parent peak was measured and separate kernel peaks were not added. Headroom is `(limit - measured usage) / limit`; the stricter lifetime peaks also clear 20% on each selected run.

Selected **1,536 MiB for the synthetic verification overlay**. 1,024 MiB failed. 2,048 MiB was unnecessary. The normal import Compose file and supported workload are unchanged. Across the selected runs, post-release publication was 78–343 ms; requests that failed and rolled back took 234–734 ms; cleanup after publication took 672–1,828 ms and cleanup after retry took 109–265 ms. The highest sampled disk allocation was 535,720 KiB. These observations are not production capacity estimates.

Reproduce with a fresh project, both import Compose files, an independently provisioned synthetic marker, and `python scripts/phase-1b-capacity.py <project>`. The override `CAPACITY_NEO4J_MEMORY_MIB` permits explicit comparisons. Raw artifacts in ignored `build/`: `phase1b-capacity-g1024r1uwbpc.json`, `phase1b-capacity-g1536r1c61ci.json`, `phase1b-capacity-g1536r2k0mh3.json`, and `phase1b-capacity-g1536r3cowra.json`. The temporary Compose stacks were stopped. Data volumes were retained.

The [Spring MVC proposal](phase-1b-spring-mvc-disposition.md) remains scoped to the verified demo and import profiles. This capacity change does not alter MVC dependencies, mappings or rendering. Both findings require explicit independent approval. Exact-SHA scans and GitHub checks still follow an explicitly authorized commit.

Post-selection verification, on the local working tree: `gradle :backend:clean :backend:test :backend:neo4jIntegrationTest --no-daemon --no-build-cache --rerun-tasks` passed in 3m 14s in Gradle 8.14.3/JDK 21; `python3 scripts/verify-neo4j-results.py` confirmed all six mandatory cases. `npm test` passed three tests, and `npm run build` passed. Demo and import-with-overlay Compose validation passed. `docker compose -p phase1b-budget-final build backend frontend` passed; `python scripts/demo-smoke.py http://127.0.0.1:18080` returned eight nodes and two hyperedges, and the Nginx deep link and proxy returned the SPA and five demo alerts. The temporary demo stack was stopped.

Post-selection Trivy 0.71.1 scans ran against exported image archives using `image --input ARCHIVE --scanners vuln --severity HIGH,CRITICAL --timeout 420s --no-progress --format json`. Frontend image ID `sha256:56c88f7015f090a920eff0c59df48251cef479f747a801eb1fd36330a1c425eb` produced zero findings. Backend image ID `sha256:f8535c1cc050a9196ad696ef439431287af473b2af4916163a09983e915845ff` produced exactly the two existing Spring MVC findings, with no suppression. Reports are stored as `build/phase1b-budget-final-frontend.json` and `build/phase1b-budget-final-backend.json`. These builds included the uncommitted working tree. They are not exact-SHA evidence.

The maintainer accepted the 1,536 MiB Neo4j budget for the synthetic verification overlay and the cgroup v1 evidence from three independent successful runs. Heap, page cache and workload are unchanged. Kernel headroom was 22–26%, with zero observed limit-hit increments, OOM kills and restarts. Cgroup v1 does not expose a separate OOM event count, paired samples are approximate, and the combined maximum is not an aggregate kernel peak. This does not establish production capacity. Merge remains gated by independent approval of both vulnerability dispositions and exact-SHA scans and hosted checks.

### Final blocker verification, 2026-11-29

Started from clean `cc9133b` on `feature/phase-1b-dataset-import`, with the static runtime already pushed. The current verification changes are local. No commit, push, merge or settings changes were performed. The [Spring MVC disposition proposal](phase-1b-spring-mvc-disposition.md) records vendor prerequisites, both profiles' effective mapping and resolver evidence, fix versions, and invalidation conditions. Both findings remain visible and pending approval.

- `gradle :backend:clean :backend:test :backend:neo4jIntegrationTest :backend:bootJar :backend:dependencyInsight --dependency spring-webmvc --configuration runtimeClasspath --no-daemon --no-build-cache --rerun-tasks` passed in 2m 53s inside the Gradle 8.14.3/JDK 21 container. The XML verifier confirmed all six mandatory cases. Listing the Boot JAR confirmed MVC/Web 6.2.19.
- Frontend `npm ci`, `npm test` (three cases) and `npm run build` passed. The full development npm audit during install reported 11 advisories. Both Compose files validated and `docker compose -p phase1b-final build backend frontend` succeeded. The seed-aware API smoke found eight nodes and two hyperedges. The SPA deep link and proxy returned HTML and demo data respectively. The unmatched API request preserved the backend's HTTP 500 instead of falling back to the SPA. Nginx config validation, absence of Node/npm/node_modules and a grep for known synthetic credential sentinel values in the built assets passed. This grep is not a comprehensive secret scanner.
- The [capacity runner](../../scripts/phase-1b-capacity.py) used the existing 100-row, 63,542-byte skewed fixture with revisions 0 through 9, three datasets and two concurrent equivalent final submissions per dataset. On each race, one upload received 429 and a retry returned the same version. Both actual import containers had two CPUs. Verified memory limits were 512 MiB API and 768 MiB Neo4j. The API JVM was configured at 128/256 MiB initial/max heap; Neo4j used 256 MiB heap and 128 MiB page cache. Host Docker Engine 29.8.1 reported 20 CPUs and 16,572,067,840 bytes. Images were API `sha256:7a8028b32d6a30158907fced190a707b8fcfee0567e4fc1e3c5231d2a7241805` and Neo4j `sha256:c5fd91e41d44858ea678813fd53f8e60602e771a7656c502385247ffbcb0aec0`.
- In the concurrent HTTP run, six paired Docker stats samples had a maximum gap of 2,016 ms. Observed maxima were 246,729,933 bytes API and 763,887,616 bytes Neo4j. The largest sum from a single stats invocation was 1,004,955,238 bytes, distinct from adding independent peaks. Observed CPU maxima were 25.81% and 199.49%. Publish/validation/retry took 3,078 / 1,422 / 1,328 ms; cleanup took 1,016 / 594 / 1,063 ms. Disk allocation before and after was 532,068 / 535,712 KiB. Both containers reported zero restarts and no OOM kill. In the earlier eight-to-ten-second serial run, the highest paired sample was 1,020,474,164 bytes and Neo4j reached 783,391,130 bytes (about 21 MiB sampled headroom).
- Run the sampler against a disposable marked stack using both `docker-compose.import.yml` and `scripts/phase-1b-capacity.compose.yml`, project `phase1b-capacity`, loopback port `18081` and a local synthetic token. Command: `python scripts/phase-1b-capacity.py phase1b-capacity`. Both temporary stacks were stopped; volumes were retained. Docker CLI samples are approximate paired observations, not a kernel aggregate peak. The two container limits sum to a conservative 1,280 MiB cap. The existing real Neo4j integration suite separately exercises revocation races, rollback, interrupted cleanup and quota. Those paths were not profiled with paired Compose stats. The HTTP fixture is near 64 KiB, not exactly 65,536 bytes. No production capacity conclusion or envelope increase is proposed.

Trivy 0.71.1 scanned both local working-tree images using `trivy image --input ARCHIVE --scanners vuln --severity HIGH,CRITICAL --timeout 420s --no-progress --format json`. It refreshed the vulnerability DB from `mirror.gcr.io/aquasec/trivy-db:2` and the backend Java DB from `mirror.gcr.io/aquasec/trivy-java-db:1`. Internal DB digests were not retained. Backend image ID `sha256:531d7494154ecbeb3167ec8589a5b2bd8eafe4f4263965ce8dd6cf9f85fe0cc4` reported two scanner Critical results, exactly the Spring MVC CVEs above. Frontend image ID `sha256:e906fae5a141d8050f96f2de14426ae51c3e49919667951f8256266f2fa470ee` reported zero High/Critical findings. JSON artifacts are `build/phase1b-final-backend.json` and `build/phase1b-final-frontend.json`. These scopes exclude build-time frontend dependencies and do not establish a clean immutable candidate.

Candidate verdict: NOT READY FOR CANDIDATE COMMIT. The isolated dense fixture demonstrated equivalent HTTP submission and cleanup with limits, but paired process measurements during competing revocation and rollback remain open. The narrowest Neo4j sampled margin was about 21 MiB; the measurement has insufficient precision to approve the envelope under contention. The two Spring dispositions require maintainer approval.

After authorization, commit the verification changes and build both images from an isolated immutable checkout, labeling the OCI revision. Record the SHA, image digests and Trivy DB metadata; scan both runtime images using read-only Docker archives and retain JSON. Push the branch and confirm Backend test, Frontend test and build, Neo4j Community integration, Docker Compose build and smoke test, and Trivy filesystem scan on the exact PR head. Obtain independent review and explicit disposition approval before preparing the merge. No ruleset changes are needed.

### Frontend runtime remediation

The Compose frontend now builds assets with `npm ci` and Vite in a separate stage and serves them with Nginx. Node, npm and esbuild are absent from the final image. Nginx preserves SPA deep links, proxies the demo API and retains the backend multipart request limit. The existing Compose check now asserts the static shell and seeded data through that proxy.

On the local working tree, the Nginx config passed validation, the deep link resolved, missing static assets returned 404, and the Compose proxy returned five open alerts. The first static image scan found six High Alpine libxml2 advisories. Upgrading from `2.13.9-r3` to `2.13.9-r5` and rescanning the image archive reported zero High/Critical findings with Trivy 0.71.1. This is local image evidence, not an exact-SHA scan of the final commit. Spring MVC dispositions, aggregate capacity evidence and final hosted checks remain open.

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

### Ripresa della verifica — 29 novembre 2026

Il checkout era pulito su `9a6e4d168af063ed456aa29fccf9be04f138b8e3`. Questo commit include i due casi HTTP, il fixture di contesa e quota, gli override delle dipendenze e l'estensione del gate XML. La sezione precedente resta il registro della baseline `a6cb36e`.

GitHub ha restituito **success** per Backend test, Frontend test and build, Neo4j Community integration, Docker Compose build and smoke test e Trivy filesystem scan su `9a6e4d1`. Il check filesystem di Trivy è informativo e distinto dalle scansioni delle immagini. [CI](https://github.com/remo-dif/fraudgraph-investigator/actions/runs/46193333468) · [Security](https://github.com/remo-dif/fraudgraph-investigator/actions/runs/46193333556)

Le immagini exact-SHA sono state ricostruite da `git archive 9a6e4d168af063ed456aa29fccf9be04f138b8e3` con label OCI `org.opencontainers.image.revision`. Identificatori locali: backend `sha256:1f1b9d980ff4c8d81b965e76e5bb3ba664c6723140744c55145f19e98a252533`, frontend `sha256:83044e2d871eee0d1b7458b0d36bf211efe44427537297a2a1681f8b708afea9`. I riferimenti di build riguardano il commit pulito prima di questo aggiornamento del registro.

`docker compose config --quiet` e `docker compose -f docker-compose.import.yml config --quiet` sono passati con configurazione sintetica. Lo smoke locale ha usato un nuovo progetto Compose con marker demo e il backend ricostruito. `python scripts/demo-smoke.py http://127.0.0.1:18080` ha verificato **8 nodi e 2 iperarchi**. `docker compose -p <progetto> down` ha fermato lo stack senza rimuovere volumi.

Verifica locale su `9a6e4d1`: `gradle :backend:clean :backend:test :backend:neo4jIntegrationTest --no-daemon --no-build-cache --rerun-tasks`, exit 0 in 3m 07s. **15 test veloci e 6 integrazioni Neo4j**, senza failure o skip. `python3 scripts/verify-neo4j-results.py` ha confermato tutti e sei i casi. Entrambi i test HTTP di flush, i due ordini di contesa, il rollback e la quota con tombstone sono passati. Log ed XML in `build/phase-1b-verification/9a6e4d168af0/`.

| Misura sintetica osservata | Valore |
| --- | ---: |
| Dieci versioni, ciascuna da 100 record e 63.542 byte | 1.575 ms complessivi |
| Lock bloccato osservato, pubblicazione prima / revoca prima | 72 / 45 ms fino all'osservazione e rilascio |
| Rollback dopo errore iniettato / cleanup al retry | 4 / 85 ms |
| Picco campionato RSS worker API / processo Neo4j | 341.608 / 666.184 KiB |
| Picco campionato allocazione `/data` | 532.140 KiB |

22 campioni, con attesa di 500 ms tra campioni. RSS Neo4j è rimasto di circa 117 MiB sotto il limite container di 768 MiB durante i campioni. RSS del worker API di circa 334 MiB è una parte del runner condiviso da 2 GiB e non va confrontato con il tetto dell'heap da 512 MiB. Il picco cgroup Neo4j non era disponibile. Mancano i picchi aggregati dei container, il margine reale del runner API e un budget misurato per lo spazio disco. Il test verifica la quota di 100 root/tombstone e la correttezza della contesa sul fixture denso. I limiti di risorse restano provvisori.

Per Spring MVC 6.2.19, la review del sorgente non ha trovato l'uso di `XsltView` o rendering di frammenti tramite SSE. Sono i prerequisiti delle due segnalazioni CVE-2026-47884 e CVE-2026-47890. Il fornitore indica un fix OSS in 7.0.9 e un fix Enterprise nella serie 6.2.20. La valutazione di non applicabilità vale per il profilo e il sorgente esaminati ed è una proposta, in attesa di approvazione. [CVE-2026-47884](https://spring.io/security/cve-2026-47884/) · [CVE-2026-47890](https://spring.io/security/cve-2026-47890/)

Trivy 0.71.1 ha completato entrambe le scansioni exact-SHA con `image --image-src docker --scanners vuln --severity HIGH,CRITICAL --timeout 420s --no-progress --format json`. Risultato: **2 Critical backend**, entrambi Spring MVC, e **49 frontend** (5 Critical e 44 High). I 13 match precedenti di Jackson, Netty e Tomcat non compaiono più. Il frontend conserva i match della toolchain Vite/esbuild, npm e dipendenze di test incluse nell'immagine dev. L'applicabilità specifica dei finding frontend resta in valutazione. I JSON `backend.json` e `frontend.json` e il CSV `disposizioni.csv` sono conservati in `build/phase-1b-verification/9a6e4d168af0/`. Il CSV documenta versione, fix segnalato, valutazione e decisione aperta per ogni match. Nessuna eccezione è approvata.

| Blocco | Stato finale |
| --- | --- |
| Ricevuta HTTP e revoca | Chiuso per il connector locale e un singolo processo. Due casi obbligatori passati localmente e gate Neo4j hosted passato. |
| Capacità e cleanup | Correttezza della contesa, rollback e quota verificata sul fixture sintetico. Blocco del budget ancora aperto per picchi aggregati e margine effettivo. |
| Scansioni e disposizioni | Exact-SHA e CI hosted verificati su `9a6e4d1`. Restano da approvare le disposizioni Spring MVC e da chiudere il triage frontend. |

`git diff --check` senza errori di whitespace. Questa ripresa modifica soltanto il registro e conserva i report storici. Nessun commit, push, merge, deploy o cambio di regole. La modifica documentale locale resta fuori dal commit valutato. Se inclusa in un nuovo commit candidato, ripetere la verifica exact-SHA e i check hosted per quel nuovo SHA.

**NO-GO.** Restano aperti il budget di capacità e le disposizioni di sicurezza. La Fase 1C non è stata avviata.

### Capacità sotto contesa e disposizioni MVC

Baseline `cc9133b`, con cambi locali di verifica. Il test usa `docker-compose.import.yml` con `scripts/phase-1b-capacity.compose.yml`, 2 CPU per servizio, API 512 MiB con heap 128–256 MiB, Neo4j 768 MiB con heap 256 MiB e page cache 128 MiB. Il connector amministrativo Neo4j è esposto soltanto su loopback nel Compose di misura e serve a coordinare il fixture. Ogni esecuzione usa un progetto nuovo, un token sintetico e un marker del datastore dedicato. I container sono fermati con `down`, senza rimozione dei volumi.

`python scripts/phase-1b-capacity.py <progetto>` legge l'uso aggregato riportato dal cgroup di entrambi i container e l'allocazione di `/data`. L'intervallo minimo tra campioni è 200 ms dopo le letture, con intervallo effettivo registrato nel JSON. In tre prove per esecuzione, sei dataset ricevono nove versioni dense ciascuno prima della contesa per la decima versione o la revoca. Il primo HTTP attende il lock nel database e il secondo riceve 429 dal gate delle ricevute. I due ordini HTTP sono un carico integrato, distinto dai test di concorrenza Neo4j che fanno competere direttamente le due transazioni. Le prove iniettano anche un vincolo temporaneo per forzare il rollback della pubblicazione, verificano zero residui, ripetono l'import, quindi verificano cleanup, tombstone e il dataset di controllo.

Prima esecuzione: 65 campioni, intervallo massimo 609 ms. API 240,59 MiB su 512 (271,41 MiB di margine campionato). Neo4j **767,40 MiB su 768** (0,60 MiB di margine). Picco campionato disco 535.672 KiB, con lettura finale di 535.716 KiB. Nessun OOM o restart. Osservazione del lock 63–110 ms, pubblicazione dopo rilascio 109–125 ms, revoca dopo rilascio 438–1.375 ms e cleanup dopo pubblicazione 906–1.704 ms. La richiesta fallita comprensiva del rollback è durata 359–407 ms, il cleanup dopo retry 125–188 ms. Non sono misure isolate del costo interno del solo rollback. Report grezzo `build/phase-1b-verification/cc9133b/phase1b-capacity-b489c6e8cc96.json`.

Seconda esecuzione su datastore nuovo: 61 campioni, intervallo massimo 547 ms. Il lock è stato trattenuto fino a osservare un campione durante ciascuna contesa. API 237,16 MiB su 512 (274,84 MiB di margine campionato). Neo4j **767,07 MiB su 768** (0,93 MiB di margine), con un incremento di **32.722** nel contatore cgroup v1 `memory.failcnt`. Tale incremento indica raggiungimenti del limite e non un numero di OOM. Nessun container è stato terminato per OOM o riavviato. Picco campionato disco 535.676 KiB, con lettura finale di 535.720 KiB. Osservazione lock 47–93 ms, pubblicazione dopo rilascio 109–141 ms, revoca dopo rilascio 609–1.641 ms e cleanup dopo pubblicazione 703–1.875 ms. Richiesta fallita comprensiva di rollback 390–500 ms. Cleanup dopo retry 140–203 ms. Report grezzo `build/phase-1b-verification/cc9133b/phase1b-capacity-38b4785541d5.json`. I JSON registrano immagini, limiti, valori in byte, campioni per fase e tempi. Il campionamento non garantisce di catturare un picco istantaneo.

Le due disposizioni Spring MVC hanno ricevuto una raccomandazione tecnica separata di non applicabilità per i profili ispezionati. Restano da approvare separatamente dal maintainer, con SHA e digest del candidato. [Proposta e revisione](phase-1b-spring-mvc-disposition.md)

Il test mirato dei mapping effettivi in entrambi i profili è passato localmente in 1m 34s. `python -m py_compile scripts/phase-1b-capacity.py` e `git diff --check` sono passati. Questa prova non è una scansione del futuro SHA candidato.

**NO-GO.** La misura a 768 MiB è ripetibile nel mostrare margine insufficiente. Il limite Neo4j resta provvisorio. Prima di preparare il candidato, scegliere un budget sintetico più ampio o un carico supportato più basso e rieseguire la stessa prova per verificare margine e pressione. Le disposizioni MVC restano in attesa di approvazione. Nessun commit, push, merge, deploy o cambio alle regole GitHub. La Fase 1C resta ferma.
