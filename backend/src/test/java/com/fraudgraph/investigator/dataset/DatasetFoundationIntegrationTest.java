package com.fraudgraph.investigator.dataset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fraudgraph.investigator.FraudGraphInvestigatorApplication;
import com.fraudgraph.investigator.config.DataSeeder;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.neo4j.driver.AuthTokens;
import org.neo4j.driver.Driver;
import org.neo4j.driver.GraphDatabase;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.web.server.servlet.context.ServletWebServerApplicationContext;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.testcontainers.containers.Neo4jContainer;

class DatasetFoundationIntegrationTest {
    private static final String DEMO_ID = "25a53ccc-5680-4303-a611-10aa3a483557";
    private static final String IMPORT_ID = "3991f65e-febe-4ea4-8f24-3ef47ea7658c";
    private static final String DIGEST = "a".repeat(64);
    private static final DatasetFoundation.Event EVENT = new DatasetFoundation.Event(
            "source", "same-event", Instant.parse("2026-01-01T12:00:00Z"), CsvPreviewValidator.EventType.ACTIVITY);

    @AfterEach
    void clearActor() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void verifiesPhysicalIsolationAndScopedPersistence() throws Exception {
        try (var imported = new Neo4jContainer<>("neo4j:5.26-community").withAdminPassword("import-test-password");
             var demo = new Neo4jContainer<>("neo4j:5.24-community").withAdminPassword("demo-test-password")) {
            imported.start();
            demo.start();
            assertRejectedWithoutChanges(imported, "import", "import-test-password", IMPORT_ID);
            mark(imported, "import", IMPORT_ID, "import-test-password");
            mark(demo, "demo", DEMO_ID, "demo-test-password");
            assertRejectedWithoutChanges(imported, "demo", "import-test-password", IMPORT_ID);
            assertRejectedWithoutChanges(demo, "import", "demo-test-password", DEMO_ID);
            assertRejectedWithoutChanges(imported, "import", "import-test-password", DEMO_ID);
            assertRejectedWithoutChanges(imported, "import", "import-test-password", "");
            assertRejectedWithoutChanges(imported, "import", "import-test-password", "invalid");
            try (var demoApp = app().run("--server.port=0", "--spring.profiles.active=demo", "--spring.neo4j.uri=" + demo.getBoltUrl(),
                    "--spring.neo4j.authentication.password=demo-test-password", "--DEMO_DATASTORE_ID=" + DEMO_ID);
                 var importApp = app().run("--server.port=0", "--spring.profiles.active=import",
                    "--IMPORT_NEO4J_URI=" + imported.getBoltUrl(), "--IMPORT_NEO4J_USERNAME=neo4j",
                    "--IMPORT_NEO4J_PASSWORD=import-test-password", "--IMPORT_DATASTORE_ID=" + IMPORT_ID)) {
                assertServletRenderingBoundary(demoApp);
                assertServletRenderingBoundary(importApp);
                assertThat(demoApp.getBeansOfType(DataSeeder.class)).hasSize(1);
                verifyDemoAlertReconciliation(demoApp.getBean(DataSeeder.class), demoApp.getBean(Driver.class));
                assertThat(importApp.getBeansOfType(DataSeeder.class)).isEmpty();
                assertThat(importApp.containsBean("dashboardController")).isFalse();
                assertThat(importApp.containsBean("datasetPreviewController")).isFalse();
                assertThat(importApp.getBeansOfType(com.fraudgraph.investigator.repository.CaseRepository.class)).isEmpty();
                int port = ((ServletWebServerApplicationContext) importApp).getWebServer().getPort();
                var request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/datasets/preview"))
                        .POST(HttpRequest.BodyPublishers.noBody()).build();
                assertThat(HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.discarding())
                        .statusCode()).isIn(401, 403);
                try (var wrong = GraphDatabase.driver(imported.getBoltUrl(),
                        AuthTokens.basic("neo4j", "demo-test-password"))) {
                    assertThatThrownBy(wrong::verifyConnectivity).isInstanceOf(org.neo4j.driver.exceptions.AuthenticationException.class);
                }

                var foundation = importApp.getBean(DatasetFoundation.class);
                var driver = importApp.getBean(Driver.class);
                foundation.initializeSchema();
                try (var session = driver.session()) {
                    assertThat(session.run("SHOW CONSTRAINTS YIELD name RETURN name").list(row -> row.get(0).asString()))
                            .containsExactlyInAnyOrder("dataset_id", "dataset_version_id", "imported_event_id",
                                    "source_namespace_id", "imported_account_id", "imported_identifier_id",
                                    "source_observation_id", "import_attempt_id");
                    session.run("CALL db.awaitIndexes(30)").consume();
                    assertThat(session.run("""
                            SHOW INDEXES YIELD owningConstraint, state
                            WHERE state = 'ONLINE' AND owningConstraint IS NOT NULL RETURN owningConstraint
                            """)
                            .list(row -> row.get(0).asString())).contains("imported_event_id");
                    assertThat(session.run("MATCH (n:Customer) RETURN count(n)").single().get(0).asLong()).isZero();
                }
                assertThatThrownBy(() -> DatasetFoundation.scope("a", "v1")).isInstanceOf(AccessDeniedException.class);
                SecurityContextHolder.getContext().setAuthentication(
                        UsernamePasswordAuthenticationToken.authenticated("without-authority", null, List.of()));
                assertThatThrownBy(() -> DatasetFoundation.scope("a", "v1")).isInstanceOf(AccessDeniedException.class);
                actor("alice");
                var a = DatasetFoundation.scope("a", "v1");
                var other = new DatasetFoundation.Event(EVENT.namespaceKey(), EVENT.externalEventId(),
                        EVENT.observedAt().plusSeconds(1), CsvPreviewValidator.EventType.REWARD);
                foundation.create(a, "1", DIGEST, DIGEST, EVENT);
                foundation.create(DatasetFoundation.scope("a", "v2"), "1", DIGEST, DIGEST, other);
                assertThat(foundation.find(a, "source", "same-event")).contains(EVENT);
                assertThat(foundation.find(DatasetFoundation.scope("a", "v2"), "source", "same-event")).contains(other);
                try (var session = driver.session()) {
                    for (String duplicate : List.of(
                            "CREATE (:Dataset {datasetId:'a'})",
                            "CREATE (:DatasetVersion {datasetId:'a',versionId:'v1'})",
                            "CREATE (:Event {datasetId:'a',versionId:'v1',namespaceKey:'source',externalEventId:'same-event'})")) {
                        assertThatThrownBy(() -> session.run(duplicate).consume())
                                .isInstanceOf(org.neo4j.driver.exceptions.ClientException.class);
                    }
                }
                assertThatThrownBy(() -> foundation.create(a, "1", DIGEST, DIGEST, EVENT))
                        .isInstanceOf(IllegalStateException.class).hasMessage("Dataset write failed");
                assertThatThrownBy(() -> DatasetFoundation.scope("", "v1")).isInstanceOf(IllegalArgumentException.class);
                assertThatThrownBy(() -> DatasetFoundation.scope("a", "")).isInstanceOf(IllegalArgumentException.class);
                assertThatThrownBy(() -> foundation.create(a, "", DIGEST, DIGEST, EVENT)).isInstanceOf(IllegalArgumentException.class);
                assertThatThrownBy(() -> foundation.create(a, "1", "", DIGEST, EVENT)).isInstanceOf(IllegalArgumentException.class);
                assertThatThrownBy(() -> foundation.create(a, "1", DIGEST, "", EVENT)).isInstanceOf(IllegalArgumentException.class);
                assertThatThrownBy(() -> new DatasetFoundation.Event("", "id", EVENT.observedAt(), EVENT.type()))
                        .isInstanceOf(IllegalArgumentException.class);
                assertThatThrownBy(() -> new DatasetFoundation.Event("source", "", EVENT.observedAt(), EVENT.type()))
                        .isInstanceOf(IllegalArgumentException.class);
                assertThatThrownBy(() -> new DatasetFoundation.Event("source", "id", null, EVENT.type()))
                        .isInstanceOf(IllegalArgumentException.class);
                assertThatThrownBy(() -> new DatasetFoundation.Event("source", "id", EVENT.observedAt(), null))
                        .isInstanceOf(IllegalArgumentException.class);
                var rollback = DatasetFoundation.scope("rollback", "v1");
                assertThatThrownBy(() -> foundation.create(rollback, "1", DIGEST, DIGEST, EVENT,
                        () -> { throw new IllegalStateException("Injected failure"); }))
                        .hasMessage("Injected failure");
                try (var session = driver.session()) {
                    assertThat(session.run("MATCH (n {datasetId:'rollback'}) RETURN count(n)").single().get(0).asLong()).isZero();
                }

                actor("bob");
                var b = DatasetFoundation.scope("b", "v1");
                foundation.create(b, "1", DIGEST, DIGEST, other);
                var inaccessible = DatasetFoundation.scope("a", "v3");
                assertThatThrownBy(() -> foundation.create(inaccessible, "1", DIGEST, DIGEST, EVENT))
                        .isInstanceOf(AccessDeniedException.class);
                assertThat(foundation.find(DatasetFoundation.scope("a", "v1"), "source", "same-event"))
                        .isEqualTo(foundation.find(DatasetFoundation.scope("missing", "v1"), "source", "same-event")).isEmpty();
                assertThatThrownBy(() -> foundation.find(a, "source", "same-event")).isInstanceOf(AccessDeniedException.class);
                try (var session = driver.session()) {
                    session.run("""
                            MATCH (v:DatasetVersion {datasetId:'b', versionId:'v1'}), (e:Event {datasetId:'a'})
                            SET e.externalEventId = 'foreign-event'
                            CREATE (v)-[:CONTAINS_EVENT {datasetId:'b', versionId:'v1'}]->(e)
                            """).consume();
                    session.run("""
                            MATCH (v:DatasetVersion {datasetId:'b', versionId:'v1'})
                            CREATE (e:Event {datasetId:'b', versionId:'v2', namespaceKey:'source',
                                externalEventId:'wrong-version', observedAt:datetime(),eventType:'ACTIVITY'})
                            CREATE (v)-[:CONTAINS_EVENT {datasetId:'b', versionId:'v1'}]->(e)
                            """).consume();
                }
                assertThat(foundation.find(b, "source", "foreign-event")).isEmpty();
                assertThat(foundation.find(b, "source", "wrong-version")).isEmpty();
                assertThat(foundation.find(b, "source", "same-event")).contains(other);
                verifyReadGuards(foundation, driver, b, other);
                verifyCompetingWrites(foundation, driver);
                var imports = importApp.getBean(DatasetImport.class);
                verifyImportRollbackAndCleanup(imports, driver);
            }
            try (var driver = GraphDatabase.driver(imported.getBoltUrl(), AuthTokens.basic("neo4j", "import-test-password"));
                 var session = driver.session()) {
                session.run("DROP CONSTRAINT imported_event_id").consume();
                session.run("CREATE CONSTRAINT imported_event_id FOR (e:WrongLabel) REQUIRE e.wrong IS UNIQUE").consume();
                assertThatThrownBy(() -> start(imported, "import", "import-test-password", IMPORT_ID))
                        .hasStackTraceContaining("Incompatible dataset constraint: imported_event_id");
                assertThat(session.run("SHOW CONSTRAINTS YIELD name,labelsOrTypes WHERE name='imported_event_id' RETURN labelsOrTypes")
                        .single().get(0).asList(org.neo4j.driver.Value::asString)).containsExactly("WrongLabel");
            }
        }
    }

    private static void verifyDemoAlertReconciliation(DataSeeder seeder, Driver driver) {
        try (var session = driver.session()) {
            // Preserve FLAGS for alert-001, but remove both parts for alert-003.
            session.run("""
                    MATCH (event:AlertEvent)
                    WHERE event.id IN ['alert-event-alert-001', 'alert-event-alert-003']
                    DETACH DELETE event
                    """).consume();
            session.run("MATCH (:Alert {id:'alert-003'})-[flag:FLAGS]->() DELETE flag").consume();
            session.run("""
                    MATCH (tx:Transaction {id:'txn-0006'})
                    CREATE (:Alert {id:'review-unrelated'})-[:FLAGS]->(tx)
                    """).consume();

            for (int restart = 0; restart < 2; restart++) {
                seeder.run();
                assertThat(session.run("""
                        MATCH (alert:Alert)-[:FLAGS]->(tx:Transaction)<-[:DERIVED_FROM]-(event:AlertEvent)
                        WHERE event.id = 'alert-event-' + alert.id
                        MATCH (alert)-[:PARTICIPATED_IN]->(event)
                        RETURN alert.id + ':' + tx.id
                        """).list(row -> row.get(0).asString())).containsExactlyInAnyOrder(
                        "alert-001:txn-0006", "alert-002:txn-loop-001", "alert-003:txn-0061",
                        "alert-004:txn-0091", "alert-005:txn-0100");
                assertThat(session.run("""
                        MATCH (:Alert {id:'review-unrelated'})-[:FLAGS]->(:Transaction {id:'txn-0006'})
                        RETURN count(*)
                        """).single().get(0).asLong()).isEqualTo(1);
                assertThat(session.run("""
                        MATCH (event:AlertEvent {id:'alert-event-review-unrelated'}) RETURN count(event)
                        """).single().get(0).asLong()).isZero();
            }
        }
    }

    private static void assertServletRenderingBoundary(org.springframework.context.ApplicationContext context) {
        var mvc = (org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping)
                context.getBean("requestMappingHandlerMapping");
        assertThat(mvc.getHandlerMethods()).isNotEmpty().allSatisfy((mapping, handler) -> {
            assertThat(mapping.getPatternValues()).noneMatch(path -> path.contains("**") || path.contains("{*"));
            assertThat(mapping.getProducesCondition().getProducibleMediaTypes())
                    .noneMatch(org.springframework.http.MediaType.TEXT_EVENT_STREAM::equals);
            assertThat(handler.getMethod().getGenericReturnType().getTypeName())
                    .doesNotContain("SseEmitter", "ResponseBodyEmitter", "FragmentsRendering", "ServerSentEvent");
        });
        assertThat(context.getBeansOfType(org.springframework.web.servlet.view.xslt.XsltViewResolver.class)).isEmpty();
        assertThat(context.getBeansOfType(org.springframework.web.servlet.view.xslt.XsltView.class)).isEmpty();
        assertThat(org.springframework.util.ClassUtils.isPresent(
                "org.springframework.web.reactive.DispatcherHandler", context.getClassLoader())).isFalse();
    }

    @Test
    @org.junit.jupiter.api.extension.ExtendWith(org.springframework.boot.test.system.OutputCaptureExtension.class)
    void verifiesSyntheticPublicationAndHttpAdmission(org.springframework.boot.test.system.CapturedOutput output) throws Exception {
        try (var db = new Neo4jContainer<>("neo4j:5.26-community").withAdminPassword("import-test-password")) {
            db.start();
            mark(db, "import", IMPORT_ID, "import-test-password");
            try (var context = app().run("--server.port=0", "--spring.profiles.active=import",
                    "--IMPORT_NEO4J_URI=" + db.getBoltUrl(), "--IMPORT_NEO4J_USERNAME=neo4j",
                    "--IMPORT_NEO4J_PASSWORD=import-test-password", "--IMPORT_DATASTORE_ID=" + IMPORT_ID,
                    "--FRAUDGRAPH_SYNTHETIC_IMPORT_TOKEN=synthetic-only-integration-token-0123456789")) {
                int port = ((ServletWebServerApplicationContext) context).getWebServer().getPort();
                verifySyntheticImport(context.getBean(DatasetImport.class), context.getBean(Driver.class), port);
                assertThat(output.getAll()).contains("Synthetic dataset request failed: requestId=")
                        .doesNotContain("sentinel-private", "sentinel-account");
            }
        }
    }

    @Test
    void holdsReceiptThroughConnectorFlush() throws Exception {
        verifyReceiptFlush(false);
    }

    @Test
    void releasesReceiptAfterConnectorFlushFailure() throws Exception {
        verifyReceiptFlush(true);
    }

    private void verifyReceiptFlush(boolean fail) throws Exception {
        var entered = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var completed = new CountDownLatch(1);
        var selected = new java.util.concurrent.atomic.AtomicReference<String>();
        var token = "synthetic-only-integration-token-0123456789";
        jakarta.servlet.Filter filter = (request, response, chain) -> {
            var http = (jakarta.servlet.http.HttpServletRequest) request;
            if (!http.getRequestURI().equals(selected.get()) || !http.getMethod().equals("POST")) {
                chain.doFilter(request, response);
                return;
            }
            try {
                chain.doFilter(request, new jakarta.servlet.http.HttpServletResponseWrapper(
                        (jakarta.servlet.http.HttpServletResponse) response) {
                    @Override
                    public void flushBuffer() throws java.io.IOException {
                        entered.countDown();
                        awaitLatch(release);
                        if (fail && selected.getAndSet(null) != null) {
                            throw new java.io.IOException("Synthetic connector flush failure");
                        }
                        super.flushBuffer();
                    }
                });
            } finally {
                completed.countDown();
            }
        };
        try (var db = new Neo4jContainer<>("neo4j:5.26-community").withAdminPassword("import-test-password")) {
            db.start();
            mark(db, "import", IMPORT_ID, "import-test-password");
            try (var context = app().initializers(application -> application.getBeanFactory().registerSingleton(
                    "syntheticFlushFilter", new org.springframework.boot.web.servlet.FilterRegistrationBean<>(filter)))
                    .run("--server.port=0", "--spring.profiles.active=import", "--IMPORT_NEO4J_URI=" + db.getBoltUrl(),
                            "--IMPORT_NEO4J_USERNAME=neo4j", "--IMPORT_NEO4J_PASSWORD=import-test-password",
                            "--IMPORT_DATASTORE_ID=" + IMPORT_ID, "--FRAUDGRAPH_SYNTHETIC_IMPORT_TOKEN=" + token)) {
                int port = ((ServletWebServerApplicationContext) context).getWebServer().getPort();
                var base = URI.create("http://localhost:" + port + "/api/datasets");
                var client = HttpClient.newHttpClient();
                var json = tools.jackson.databind.json.JsonMapper.builder().build();
                var created = client.send(receiptRequest(base, token).POST(HttpRequest.BodyPublishers.noBody()).build(),
                        HttpResponse.BodyHandlers.ofString());
                assertThat(created.statusCode()).isEqualTo(201);
                var id = java.util.UUID.fromString(json.readTree(created.body()).get("datasetId").asText());
                var dataset = URI.create(base + "/" + id);
                byte[] csv = denseCsv(1, 0);
                var validation = receiptRequest(URI.create(dataset + "/validation"), token)
                        .header("Content-Type", "text/csv").POST(HttpRequest.BodyPublishers.ofByteArray(csv)).build();
                var validated = client.send(validation, HttpResponse.BodyHandlers.ofString());
                assertThat(validated.statusCode()).isEqualTo(200);
                var receipt = json.readTree(validated.body());
                var versions = URI.create(dataset + "/versions");
                selected.set(versions.getPath());
                var publish = receiptRequest(versions, token).header("Content-Type", "text/csv")
                        .header("X-Content-Sha256", receipt.at("/validation/digest").asText())
                        .header("X-Mapping-Sha256", receipt.get("mappingDigest").asText())
                        .header("X-Contract-Version", receipt.get("contractVersion").asText())
                        .header("X-Source-Namespace", "synthetic")
                        .POST(HttpRequest.BodyPublishers.ofByteArray(csv)).build();
                var deletion = receiptRequest(dataset, token).DELETE().build();
                var driver = context.getBean(Driver.class);
                var response = client.sendAsync(publish, HttpResponse.BodyHandlers.ofString());
                try {
                    awaitLatch(entered);
                    assertThat(client.send(deletion, HttpResponse.BodyHandlers.discarding()).statusCode()).isEqualTo(429);
                    try (var session = driver.session()) {
                        assertThat(session.run("""
                                MATCH (d:Dataset {datasetId:$id})-[:HAS_VERSION]->(v:DatasetVersion)
                                RETURN d.lifecycleState, count(v)
                                """, java.util.Map.of("id", id.toString())).single().values())
                                .containsExactly(org.neo4j.driver.Values.value("ACTIVE"), org.neo4j.driver.Values.value(1L));
                    }
                } finally {
                    release.countDown();
                }
                awaitLatch(completed);
                if (!fail) {
                    var published = response.get(10, TimeUnit.SECONDS);
                    assertThat(published.statusCode()).isEqualTo(200);
                    assertThat(published.body()).contains("versionId");
                } else {
                    assertThat(selected.get()).isNull();
                    try {
                        response.get(10, TimeUnit.SECONDS);
                    } catch (java.util.concurrent.ExecutionException failedResponse) {
                        assertThat(failedResponse.getCause()).isInstanceOf(java.io.IOException.class);
                    }
                }
                assertThat(client.send(deletion, HttpResponse.BodyHandlers.discarding()).statusCode()).isEqualTo(204);
                assertTombstone(driver, id);
                var revoked = client.send(validation, HttpResponse.BodyHandlers.ofString());
                assertThat(revoked.statusCode()).isEqualTo(404);
                assertThat(revoked.body()).contains("DATASET_UNAVAILABLE").doesNotContain("digest", "versionId");
            } finally {
                release.countDown();
            }
        }
    }

    private static HttpRequest.Builder receiptRequest(URI uri, String token) {
        return HttpRequest.newBuilder(uri).timeout(java.time.Duration.ofSeconds(10))
                .header("Authorization", "Bearer " + token);
    }

    @Test
    void serializesPublicationAndRevocationInBothOrders() throws Exception {
        try (var db = new Neo4jContainer<>("neo4j:5.26-community").withAdminPassword("import-test-password")
                .withEnv("NEO4J_server_memory_heap_initial__size", "256m")
                .withEnv("NEO4J_server_memory_heap_max__size", "256m")
                .withEnv("NEO4J_server_memory_pagecache_size", "128m")
                .withCreateContainerCmdModifier(command -> command.getHostConfig().withMemory(768L * 1024 * 1024))) {
            db.start();
            mark(db, "import", IMPORT_ID, "import-test-password");
            try (var context = start(db, "import", "import-test-password", IMPORT_ID);
                 var samples = new CapacitySamples(db)) {
                actor("race-owner");
                var imports = context.getBean(DatasetImport.class);
                var driver = context.getBean(Driver.class);
                byte[] csv = denseCsv(100, 0);
                var control = imports.createDataset();
                var digest = imports.validate(control, csv).digest();
                var controlVersion = imports.publish(control, "source", csv, digest, CanonicalDataset.MAPPING, "1");
                for (boolean publishFirst : List.of(true, false)) {
                    var dataset = imports.createDataset();
                    for (int revision = 1; revision < 10; revision++) {
                        byte[] previous = denseCsv(100, revision);
                        imports.publish(dataset, "source", previous, imports.validate(dataset, previous).digest(),
                                CanonicalDataset.MAPPING, "1");
                    }
                    var locked = new java.util.concurrent.CountDownLatch(1);
                    var release = new java.util.concurrent.CountDownLatch(1);
                    Runnable holdLock = () -> {
                        locked.countDown();
                        awaitLatch(release);
                    };
                    try (var workers = java.util.concurrent.Executors.newFixedThreadPool(2)) {
                        var first = workers.submit(() -> {
                            actor("race-owner");
                            try {
                                if (publishFirst) {
                                    imports.publish(dataset, "source", csv, digest, CanonicalDataset.MAPPING, "1", holdLock);
                                } else {
                                    imports.delete(dataset, holdLock, () -> {});
                                }
                            } finally {
                                clearActor();
                            }
                        });
                        try {
                            awaitLatch(locked);
                            var second = workers.submit(() -> {
                                actor("race-owner");
                                try {
                                    if (publishFirst) {
                                        imports.delete(dataset);
                                    } else {
                                        assertThatThrownBy(() -> imports.publish(dataset, "source", csv, digest,
                                                CanonicalDataset.MAPPING, "1")).isInstanceOf(DatasetImport.Unavailable.class);
                                    }
                                } finally {
                                    clearActor();
                                }
                            });
                            long waiting = System.nanoTime();
                            try {
                                awaitBlockedDatasetLock(driver);
                            } finally {
                                release.countDown();
                            }
                            System.out.printf("PHASE1B contention publish_first=%s observed_lock_wait_ms=%d%n",
                                    publishFirst, (System.nanoTime() - waiting) / 1_000_000);
                            first.get(15, java.util.concurrent.TimeUnit.SECONDS);
                            second.get(15, java.util.concurrent.TimeUnit.SECONDS);
                        } finally {
                            release.countDown();
                        }
                    }
                    assertTombstone(driver, dataset);
                    assertThatThrownBy(() -> imports.publish(dataset, "source", csv, digest, CanonicalDataset.MAPPING, "1"))
                            .isInstanceOf(DatasetImport.Unavailable.class);
                }

                var rollbackStarted = new java.util.concurrent.atomic.AtomicLong();
                assertThatThrownBy(() -> imports.delete(control, () -> {}, () -> {
                    rollbackStarted.set(System.nanoTime());
                    throw new IllegalStateException("Simulated cleanup failure");
                })).hasMessage("Simulated cleanup failure");
                System.out.printf("PHASE1B cleanup_rollback_ms=%d%n",
                        (System.nanoTime() - rollbackStarted.get()) / 1_000_000);
                assertThatThrownBy(() -> imports.validate(control, csv)).isInstanceOf(DatasetImport.Unavailable.class);
                try (var session = driver.session()) {
                    var remainingEvidence = session.run("""
                            MATCH (d:Dataset {datasetId:$id})-[:HAS_VERSION]->(v:DatasetVersion)
                                -[:CONTAINS_EVENT]->(:Event)<-[:INITIATED]-(:Account)
                            RETURN d.lifecycleState, v.versionId, count(*) AS evidencePaths
                            """, java.util.Map.of("id", control.toString())).single().values();
                    assertThat(remainingEvidence).containsExactly(org.neo4j.driver.Values.value("DELETING"),
                            org.neo4j.driver.Values.value(controlVersion.toString()), org.neo4j.driver.Values.value(100L));
                }
                long cleanupStarted = System.nanoTime();
                imports.delete(control);
                System.out.printf("PHASE1B cleanup_retry_ms=%d%n", (System.nanoTime() - cleanupStarted) / 1_000_000);
                assertTombstone(driver, control);
                measureSyntheticCapacity(imports, driver, db);
                verifyRootQuota(imports, driver);
            }
        }
    }

    private static final class CapacitySamples implements AutoCloseable {
        private final Neo4jContainer<?> db;
        private final java.util.concurrent.ScheduledExecutorService sampler =
                java.util.concurrent.Executors.newSingleThreadScheduledExecutor();
        private final java.util.concurrent.ScheduledFuture<?> periodic;
        private long apiRssKiB;
        private long neo4jRssKiB;
        private long diskKiB;
        private int count;

        CapacitySamples(Neo4jContainer<?> db) throws Exception {
            this.db = db;
            try {
                sample();
            } catch (Exception failure) {
                sampler.close();
                throw failure;
            }
            periodic = sampler.scheduleWithFixedDelay(() -> {
                try {
                    sample();
                } catch (Exception failure) {
                    throw new IllegalStateException("Synthetic capacity sampling failed", failure);
                }
            }, 500, 500, TimeUnit.MILLISECONDS);
        }

        private void sample() throws Exception {
            var apiStatus = java.nio.file.Path.of("/proc/self/status");
            if (java.nio.file.Files.isReadable(apiStatus)) {
                apiRssKiB = Math.max(apiRssKiB, java.nio.file.Files.readAllLines(apiStatus).stream()
                        .filter(line -> line.startsWith("VmRSS:"))
                        .mapToLong(line -> Long.parseLong(line.split("\\s+")[1])).findFirst().orElseThrow());
            }
            var resources = db.execInContainer("sh", "-ec",
                    "for p in /proc/[0-9]*/comm; do if [ \"$(cat \"$p\" 2>/dev/null)\" = java ]; then "
                    + "awk '/^VmRSS:/ {print $2}' \"${p%/comm}/status\"; fi; done; du -sk /data | cut -f1");
            assertThat(resources.getExitCode()).isZero();
            var lines = resources.getStdout().strip().lines().mapToLong(Long::parseLong).toArray();
            assertThat(lines.length).isGreaterThanOrEqualTo(2);
            for (int index = 0; index < lines.length - 1; index++) {
                neo4jRssKiB = Math.max(neo4jRssKiB, lines[index]);
            }
            diskKiB = Math.max(diskKiB, lines[lines.length - 1]);
            count++;
        }

        @Override
        public void close() throws Exception {
            sampler.shutdown();
            assertThat(sampler.awaitTermination(15, TimeUnit.SECONDS)).isTrue();
            if (!periodic.isCancelled()) {
                periodic.get(1, TimeUnit.SECONDS);
            }
            sample();
            System.out.printf("PHASE1B sampled interval_ms=500 samples=%d api_rss_kib=%d neo4j_rss_kib=%d disk_kib=%d api_max_heap_bytes=%d%n",
                    count, apiRssKiB, neo4jRssKiB, diskKiB, Runtime.getRuntime().maxMemory());
        }
    }

    private static void measureSyntheticCapacity(DatasetImport imports, Driver driver, Neo4jContainer<?> db)
            throws Exception {
        var startingDisk = db.execInContainer("du", "-sk", "/data");
        assertThat(startingDisk.getExitCode()).isZero();
        for (int count : List.of(10, 50, 100)) {
            var dataset = imports.createDataset();
            int versions = count == 100 ? 10 : 1;
            long elapsed = 0;
            int bytes = 0;
            for (int revision = 0; revision < versions; revision++) {
                byte[] input = denseCsv(count, revision);
                bytes = input.length;
                if (count == 100) {
                    assertThat(bytes).isBetween(60 * 1024, CanonicalDataset.BYTE_LIMIT);
                }
                long started = System.nanoTime();
                var digest = imports.validate(dataset, input).digest();
                imports.publish(dataset, "synthetic", input, digest, CanonicalDataset.MAPPING, "1");
                elapsed += System.nanoTime() - started;
            }
            try (var session = driver.session()) {
                var params = java.util.Map.<String, Object>of("id", dataset.toString());
                long nodes = session.run("MATCH (n {datasetId:$id}) RETURN count(n)", params).single().get(0).asLong();
                long relationships = session.run("MATCH ()-[r {datasetId:$id}]->() RETURN count(r)", params)
                        .single().get(0).asLong();
                assertThat(session.run("MATCH (e:Event {datasetId:$id}) RETURN count(e)", params)
                        .single().get(0).asLong()).isEqualTo((long) count * versions);
                System.out.printf("PHASE1B capacity rows=%d versions=%d bytes=%d elapsed_ms=%d nodes=%d relationships=%d%n",
                        count, versions, bytes, elapsed / 1_000_000, nodes, relationships);
            }
            imports.delete(dataset);
        }
        var endingDisk = db.execInContainer("du", "-sk", "/data");
        assertThat(endingDisk.getExitCode()).isZero();
        var memory = db.execInContainer("cat", "/sys/fs/cgroup/memory.peak");
        long heapUsed = java.lang.management.ManagementFactory.getMemoryMXBean().getHeapMemoryUsage().getUsed();
        System.out.printf("PHASE1B resources disk_before_kib=%s disk_after_kib=%s neo4j_peak_bytes=%s runner_heap_used_bytes=%d%n",
                startingDisk.getStdout().strip().split("\\s+")[0], endingDisk.getStdout().strip().split("\\s+")[0],
                memory.getExitCode() == 0 ? memory.getStdout().strip() : "unavailable", heapUsed);
    }

    private static byte[] denseCsv(int count, int revision) {
        var csv = new StringBuilder("account_id,event_id,event_type,timestamp,campaign_id,device_id,ip_token,beneficiary_id,reward_amount,payout_amount,currency,status,fraud_flag\n");
        for (int i = 0; i < count; i++) {
            csv.append("account-").append(i % 10).append(",event-").append(i)
                    .append(",REWARD,2026-01-01T00:00:00Z,campaign,device-").append(i < 90 ? 0 : i)
                    .append(count == 100 ? "d".repeat(180) : "")
                    .append(",shared-network").append(count == 100 ? "n".repeat(170) : "")
                    .append(",beneficiary-").append(revision).append(count == 100 ? "b".repeat(160) : "")
                    .append(",1.00,2.00,EUR,COMPLETED,false\n");
        }
        return csv.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8);
    }

    private void verifyRootQuota(DatasetImport imports, Driver driver) throws Exception {
        try (var session = driver.session()) {
            long roots = session.run("MATCH (d:Dataset) RETURN count(d)").single().get(0).asLong();
            session.run("""
                    UNWIND range(1, $missing) AS fixture
                    CREATE (:Dataset {datasetId:randomUUID(), ownerActorKey:'test-issuer:race-owner',
                                      lifecycleState:'ACTIVE', createdAt:datetime()})
                    """, java.util.Map.of("missing", 99 - roots)).consume();
        }
        var start = new java.util.concurrent.CyclicBarrier(2);
        try (var workers = java.util.concurrent.Executors.newFixedThreadPool(2)) {
            java.util.concurrent.Callable<java.util.Optional<java.util.UUID>> create = () -> {
                actor("race-owner");
                try {
                    start.await(5, TimeUnit.SECONDS);
                    return java.util.Optional.of(imports.createDataset());
                } catch (IllegalArgumentException full) {
                    assertThat(full).hasMessage("Synthetic datastore quota reached");
                    return java.util.Optional.empty();
                } finally {
                    clearActor();
                }
            };
            var first = workers.submit(create);
            var second = workers.submit(create);
            var winners = java.util.stream.Stream.of(first.get(15, TimeUnit.SECONDS), second.get(15, TimeUnit.SECONDS))
                    .flatMap(java.util.Optional::stream).toList();
            assertThat(winners).hasSize(1);
            try (var session = driver.session()) {
                assertThat(session.run("MATCH (d:Dataset) RETURN count(d)").single().get(0).asLong()).isEqualTo(100);
            }
            imports.delete(winners.getFirst());
            assertTombstone(driver, winners.getFirst());
        }
        assertThatThrownBy(imports::createDataset).hasMessage("Synthetic datastore quota reached");
        try (var session = driver.session()) {
            assertThat(session.run("MATCH (d:Dataset) RETURN count(d)").single().get(0).asLong()).isEqualTo(100);
        }
    }

    private static void awaitBlockedDatasetLock(Driver driver) throws InterruptedException {
        long deadline = System.nanoTime() + java.time.Duration.ofSeconds(5).toNanos();
        try (var session = driver.session()) {
            while (System.nanoTime() < deadline) {
                if (session.run("""
                        SHOW TRANSACTIONS YIELD status, currentQuery
                        WHERE status STARTS WITH 'Blocked' AND currentQuery CONTAINS $lock
                        RETURN count(*)
                        """, java.util.Map.of("lock", "SET d.lifecycleLock=randomUUID()"))
                        .single().get(0).asLong() > 0) {
                    return;
                }
                Thread.sleep(25);
            }
        }
        throw new AssertionError("Competing transaction never waited on the dataset lock");
    }

    private static void awaitLatch(java.util.concurrent.CountDownLatch latch) {
        try {
            assertThat(latch.await(7, java.util.concurrent.TimeUnit.SECONDS)).isTrue();
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new AssertionError("Dataset contention test interrupted", interrupted);
        }
    }

    private static void assertTombstone(Driver driver, java.util.UUID dataset) {
        var params = java.util.Map.<String, Object>of("id", dataset.toString());
        try (var session = driver.session()) {
            assertThat(session.run("MATCH (n {datasetId:$id}) RETURN n.lifecycleState", params)
                    .list(row -> row.get(0).asString())).containsExactly("DELETED");
            assertThat(session.run("MATCH ()-[r {datasetId:$id}]->() RETURN count(r)", params)
                    .single().get(0).asLong()).isZero();
        }
    }

    private void verifyImportRollbackAndCleanup(DatasetImport service, Driver driver) {
        actor("rollback-owner");
        var id = service.createDataset();
        var params = java.util.Map.<String, Object>of("id", id.toString());
        byte[] csv = """
                account_id,event_id,event_type,timestamp,fraud_flag
                account,event-1,ACTIVITY,2026-01-01T12:00:00Z,true
                account,event-2,ACTIVITY,2026-01-01T12:00:01Z,true
                """.getBytes(java.nio.charset.StandardCharsets.UTF_8);
        var receipt = service.validate(id, csv);
        try (var session = driver.session()) {
            session.run("CREATE CONSTRAINT test_force_rollback FOR (e:Event) REQUIRE e.fraudFlag IS UNIQUE").consume();
            try {
                assertThatThrownBy(() -> service.publish(id, "source", csv, receipt.digest(), CanonicalDataset.MAPPING, "1"))
                        .hasMessage("Dataset operation failed");
                assertThat(session.run("MATCH (n {datasetId:$id}) RETURN count(n)", params)
                        .single().get(0).asLong()).isEqualTo(1);
                assertThat(session.run("MATCH ()-[r {datasetId:$id}]->() RETURN count(r)", params)
                        .single().get(0).asLong()).isZero();
            } finally {
                session.run("DROP CONSTRAINT test_force_rollback").consume();
            }
            var version = service.publish(id, "source", csv, receipt.digest(), CanonicalDataset.MAPPING, "1");
            assertThat(service.publish(id, "source", csv, receipt.digest(), CanonicalDataset.MAPPING, "1")).isEqualTo(version);

            // Reproduce a process stopping after revocation committed and before cleanup began.
            session.run("MATCH (d:Dataset {datasetId:$id}) SET d.lifecycleState='DELETING'", params).consume();
            assertThatThrownBy(() -> service.validate(id, csv)).isInstanceOf(DatasetImport.Unavailable.class);
            assertThatThrownBy(() -> service.publish(id, "source", csv, receipt.digest(), CanonicalDataset.MAPPING, "1"))
                    .isInstanceOf(DatasetImport.Unavailable.class);
            service.delete(id);
            assertThat(session.run("MATCH (n {datasetId:$id}) RETURN n.lifecycleState", params)
                    .list(row -> row.get(0).asString())).containsExactly("DELETED");
            assertThat(session.run("MATCH ()-[r {datasetId:$id}]->() RETURN count(r)", params)
                    .single().get(0).asLong()).isZero();
        }
    }

    private void verifySyntheticImport(DatasetImport service, Driver driver, int port) throws Exception {
        byte[] csv = """
                account_id,event_id,event_type,timestamp,device_id,ip_token
                sentinel-account,e1,ACTIVITY,2026-01-01T12:00:00Z,device-a,ip-a
                sentinel-account,e1,ACTIVITY,2026-01-01T12:00:00Z,device-a,ip-a
                """.getBytes(java.nio.charset.StandardCharsets.UTF_8);
        actor("import-owner");
        var id = service.createDataset();
        var receipt = service.validate(id, csv);
        assertThat(receipt.rows()).isEqualTo(2);
        assertThat(receipt.events()).isEqualTo(1);
        assertThatThrownBy(() -> service.publish(id, "source", csv, DIGEST, CanonicalDataset.MAPPING, "1"))
                .isInstanceOf(IllegalArgumentException.class);
        java.util.UUID version;
        try (var workers = java.util.concurrent.Executors.newFixedThreadPool(2)) {
            var barrier = new java.util.concurrent.CyclicBarrier(2);
            java.util.concurrent.Callable<java.util.UUID> publish = () -> {
                actor("import-owner");
                try {
                    barrier.await(10, java.util.concurrent.TimeUnit.SECONDS);
                    return service.publish(id, "source", csv, receipt.digest(), CanonicalDataset.MAPPING, "1");
                } finally {
                    clearActor();
                }
            };
            var first = workers.submit(publish);
            var second = workers.submit(publish);
            version = first.get(30, java.util.concurrent.TimeUnit.SECONDS);
            assertThat(second.get(30, java.util.concurrent.TimeUnit.SECONDS)).isEqualTo(version);
        }
        assertThat(service.publish(id, "source", csv, receipt.digest(), CanonicalDataset.MAPPING, "1")).isEqualTo(version);
        byte[] correction = new String(csv, java.nio.charset.StandardCharsets.UTF_8)
                .replace("device-a", "device-b").getBytes(java.nio.charset.StandardCharsets.UTF_8);
        var corrected = service.publish(id, "source", correction, service.validate(id, correction).digest(),
                CanonicalDataset.MAPPING, "1");
        assertThat(corrected).isNotEqualTo(version);
        var scope = java.util.Map.<String, Object>of("id", id.toString());
        try (var session = driver.session()) {
            assertThat(session.run("MATCH (e:Event {datasetId:$id}) RETURN count(e)", scope)
                    .single().get(0).asLong()).isEqualTo(2);
            assertThat(session.run("""
                    MATCH (e:Event {datasetId:$id})-[:SUPPORTED_BY]->(o:SourceObservation {field:'device_id'})
                    RETURN DISTINCT o.recordNumber ORDER BY o.recordNumber
                    """, scope).list(row -> row.get(0).asLong())).containsExactly(2L, 3L);
        }
        actor("different-owner");
        assertThatThrownBy(() -> service.delete(id)).isInstanceOf(DatasetImport.Unavailable.class);
        actor("import-owner");
        service.delete(id);
        service.delete(id);
        assertThatThrownBy(() -> service.publish(id, "source", csv, receipt.digest(), CanonicalDataset.MAPPING, "1"))
                .isInstanceOf(DatasetImport.Unavailable.class);
        try (var session = driver.session()) {
            assertThat(session.run("MATCH (n {datasetId:$id}) RETURN labels(n), n.lifecycleState", scope)
                    .list(row -> row.get(1).asString())).containsExactly("DELETED");
        }

        String base = "http://localhost:" + port + "/api/datasets";
        var client = HttpClient.newHttpClient();
        var unauthenticated = client.send(HttpRequest.newBuilder(URI.create(base))
                .POST(HttpRequest.BodyPublishers.noBody()).build(), HttpResponse.BodyHandlers.ofString());
        assertThat(unauthenticated.statusCode()).isIn(401, 403);
        String token = "Bearer synthetic-only-integration-token-0123456789";
        var created = client.send(HttpRequest.newBuilder(URI.create(base)).header("Authorization", token)
                .header("X-Actor", "ignored-client-actor").POST(HttpRequest.BodyPublishers.noBody()).build(),
                HttpResponse.BodyHandlers.ofString());
        assertThat(created.statusCode()).isEqualTo(201);
        String httpId = tools.jackson.databind.json.JsonMapper.builder().build().readTree(created.body()).get("datasetId").asText();
        try (var session = driver.session()) {
            assertThat(session.run("MATCH (d:Dataset {datasetId:$id}) RETURN d.ownerActorKey",
                    java.util.Map.of("id", httpId)).single().get(0).asString()).isEqualTo("synthetic-dev:operator");
        }
        var validation = URI.create(base + "/" + httpId + "/validation");
        var valid = client.send(HttpRequest.newBuilder(validation).header("Authorization", token)
                .header("Content-Type", "text/csv").POST(HttpRequest.BodyPublishers.ofByteArray(csv)).build(),
                HttpResponse.BodyHandlers.ofString());
        assertThat(valid.statusCode()).isEqualTo(200);
        assertThat(valid.body()).contains("\"events\":1").doesNotContain("sentinel-account", "device-a");
        var malformed = client.send(HttpRequest.newBuilder(validation).header("Authorization", token)
                .header("Content-Type", "text/csv").POST(HttpRequest.BodyPublishers.ofString(
                        "account_id,event_id,event_type,timestamp\nsentinel-private,e,ACTIVITY,invalid")).build(),
                HttpResponse.BodyHandlers.ofString());
        assertThat(malformed.statusCode()).isEqualTo(422);
        assertThat(malformed.headers().firstValue("X-Request-Id")).isPresent();
        assertThat(malformed.body()).contains("INVALID_VALUE").doesNotContain("sentinel-private");
        var oversized = client.send(HttpRequest.newBuilder(validation).header("Authorization", token)
                .header("Content-Type", "text/csv")
                .POST(HttpRequest.BodyPublishers.ofByteArray(new byte[CanonicalDataset.BYTE_LIMIT + 1])).build(),
                HttpResponse.BodyHandlers.ofString());
        assertThat(oversized.statusCode()).isEqualTo(413);
        var body = tools.jackson.databind.json.JsonMapper.builder().build().readTree(valid.body());
        var published = client.send(HttpRequest.newBuilder(URI.create(base + "/" + httpId + "/versions"))
                .header("Authorization", token).header("Content-Type", "text/csv")
                .header("X-Source-Namespace", "synthetic")
                .header("X-Content-Sha256", body.get("validation").get("digest").asText())
                .header("X-Mapping-Sha256", body.get("mappingDigest").asText())
                .header("X-Contract-Version", body.get("contractVersion").asText())
                .POST(HttpRequest.BodyPublishers.ofByteArray(csv)).build(), HttpResponse.BodyHandlers.ofString());
        assertThat(published.statusCode()).isEqualTo(200);
        assertThat(published.body()).contains("versionId").doesNotContain("sentinel-account");
        verifySlowUploadDoesNotBlockRevocation(port, client, base, httpId, token);
    }

    private void verifySlowUploadDoesNotBlockRevocation(int port, HttpClient client, String base,
                                                        String id, String token) throws Exception {
        URI validation = URI.create(base + "/" + id + "/validation");
        var unsupported = client.send(HttpRequest.newBuilder(validation).header("Authorization", token)
                .header("Content-Type", "multipart/form-data; boundary=sentinel-boundary")
                .POST(HttpRequest.BodyPublishers.ofString("private-sentinel")).build(),
                HttpResponse.BodyHandlers.ofString());
        assertThat(unsupported.statusCode()).isEqualTo(415);
        assertThat(unsupported.body()).contains("UNSUPPORTED_UPLOAD_MEDIA").doesNotContain("private-sentinel");

        try (var stalled = new java.net.Socket("localhost", port)) {
            stalled.setSoTimeout(5_000);
            stalled.getOutputStream().write(("""
                    POST %s HTTP/1.1\r
                    Host: localhost:%d\r
                    Authorization: %s\r
                    Content-Type: text/csv\r
                    Content-Length: 32\r
                    Expect: 100-continue\r
                    Connection: close\r
                    \r
                    """).formatted(validation.getRawPath(), port, token)
                    .getBytes(java.nio.charset.StandardCharsets.US_ASCII));
            var response = new java.io.BufferedReader(new java.io.InputStreamReader(stalled.getInputStream(),
                    java.nio.charset.StandardCharsets.US_ASCII));
            assertThat(response.readLine()).contains(" 100 ");
            assertThat(response.readLine()).isEmpty();
            stalled.getOutputStream().write('x');
            int status = 0;
            for (int attempt = 0; attempt < 10 && status != 429; attempt++) {
                status = client.send(HttpRequest.newBuilder(validation).header("Authorization", token)
                        .header("Content-Type", "text/csv").timeout(java.time.Duration.ofSeconds(3))
                        .POST(HttpRequest.BodyPublishers.ofString("invalid")).build(),
                        HttpResponse.BodyHandlers.discarding()).statusCode();
                if (status != 429) {
                    Thread.sleep(25);
                }
            }
            assertThat(status).isEqualTo(429);
            var deleted = client.send(HttpRequest.newBuilder(URI.create(base + "/" + id))
                    .header("Authorization", token).timeout(java.time.Duration.ofSeconds(3)).DELETE().build(),
                    HttpResponse.BodyHandlers.discarding());
            assertThat(deleted.statusCode()).isEqualTo(204);
            // Verify bounded connection teardown, including when the connector owns the response.
            while (response.readLine() != null) {
                // The socket deadline fails the test if the stalled connection remains open.
            }
        }

        var afterward = client.send(HttpRequest.newBuilder(validation).header("Authorization", token)
                .header("Content-Type", "text/csv").POST(HttpRequest.BodyPublishers.ofString("invalid")).build(),
                HttpResponse.BodyHandlers.ofString());
        assertThat(afterward.statusCode()).isEqualTo(404);
        assertThat(afterward.body()).contains("DATASET_UNAVAILABLE");
    }

    @Test
    void rejectsAmbiguousProfilesAndMissingImportSettings() {
        assertThatThrownBy(() -> app().run("--server.port=0", "--spring.profiles.active=demo,import"))
                .hasStackTraceContaining("Select exactly one runtime profile");
        assertThatThrownBy(() -> app().run("--server.port=0", "--spring.profiles.active=import", "--IMPORT_NEO4J_URI=",
                "--IMPORT_NEO4J_USERNAME=", "--IMPORT_NEO4J_PASSWORD="))
                .hasStackTraceContaining("Dedicated Neo4j import configuration is required");
    }

    private SpringApplicationBuilder app() {
        return new SpringApplicationBuilder(FraudGraphInvestigatorApplication.class);
    }

    private void verifyReadGuards(DatasetFoundation foundation, Driver driver, DatasetFoundation.Scope scope,
                                  DatasetFoundation.Event expected) {
        try (var session = driver.session()) {
            for (String[] mutation : List.of(
                    new String[]{"MATCH (d:Dataset {datasetId:'b'}) SET d.lifecycleState='DISABLED'",
                            "MATCH (d:Dataset {datasetId:'b'}) SET d.lifecycleState='ACTIVE'"},
                    new String[]{"MATCH (v:DatasetVersion {datasetId:'b',versionId:'v1'}) SET v.state='DRAFT'",
                            "MATCH (v:DatasetVersion {datasetId:'b',versionId:'v1'}) SET v.state='PUBLISHED'"},
                    new String[]{"MATCH (:Dataset {datasetId:'b'})-[r:HAS_VERSION]->() SET r.datasetId='wrong'",
                            "MATCH (:Dataset {datasetId:'b'})-[r:HAS_VERSION]->() SET r.datasetId='b'"},
                    new String[]{"MATCH (:DatasetVersion {datasetId:'b'})-[r:CONTAINS_EVENT]->(:Event {datasetId:'b',externalEventId:'same-event'}) SET r.versionId='wrong'",
                            "MATCH (:DatasetVersion {datasetId:'b'})-[r:CONTAINS_EVENT]->(:Event {datasetId:'b',externalEventId:'same-event'}) SET r.versionId='v1'"},
                    new String[]{"MATCH (:Dataset {datasetId:'b'})-[:HAS_VERSION]->(v:DatasetVersion) SET v.datasetId='wrong'",
                            "MATCH (:Dataset {datasetId:'b'})-[:HAS_VERSION]->(v:DatasetVersion) SET v.datasetId='b'"})) {
                session.run(mutation[0]).consume();
                assertThat(foundation.find(scope, "source", "same-event")).isEmpty();
                session.run(mutation[1]).consume();
                assertThat(foundation.find(scope, "source", "same-event")).contains(expected);
            }
            session.run("MATCH (d:Dataset {datasetId:'b'}) SET d.lifecycleState='DISABLED'").consume();
            assertThatThrownBy(() -> foundation.create(DatasetFoundation.scope("b", "v3"), "1", DIGEST, DIGEST, EVENT))
                    .isInstanceOf(AccessDeniedException.class);
        }
    }

    private void verifyCompetingWrites(DatasetFoundation foundation, Driver driver) throws Exception {
        var start = new java.util.concurrent.CyclicBarrier(2);
        try (var workers = java.util.concurrent.Executors.newFixedThreadPool(2)) {
            java.util.concurrent.Callable<Boolean> write = () -> {
                actor("race-owner");
                try {
                    start.await(10, java.util.concurrent.TimeUnit.SECONDS);
                    foundation.create(DatasetFoundation.scope("race", "v1"), "1", DIGEST, DIGEST, EVENT);
                    return true;
                } catch (IllegalStateException failure) {
                    assertThat(failure).hasMessage("Dataset write failed");
                    return false;
                } finally {
                    clearActor();
                }
            };
            var first = workers.submit(write);
            var second = workers.submit(write);
            assertThat(List.of(first.get(30, java.util.concurrent.TimeUnit.SECONDS),
                    second.get(30, java.util.concurrent.TimeUnit.SECONDS))).containsExactlyInAnyOrder(true, false);
        }
        try (var session = driver.session()) {
            assertThat(session.run("MATCH (n {datasetId:'race'}) RETURN count(n)").single().get(0).asLong()).isEqualTo(3);
            assertThat(session.run("MATCH ()-[r {datasetId:'race'}]->() RETURN count(r)").single().get(0).asLong()).isEqualTo(2);
            assertThat(session.run("""
                    MATCH (:Dataset {datasetId:'race'})-[:HAS_VERSION]->(:DatasetVersion)-[:CONTAINS_EVENT]->(:Event)
                    RETURN count(*)
                    """).single().get(0).asLong()).isEqualTo(1);
        }
    }

    private void mark(Neo4jContainer<?> db, String role, String id, String password) {
        try (var driver = GraphDatabase.driver(db.getBoltUrl(), AuthTokens.basic("neo4j", password));
             var session = driver.session()) {
            session.run("CREATE (:FraudGraphDatastoreIdentity {role:$role,instanceId:$id})",
                    java.util.Map.of("role", role, "id", id)).consume();
        }
    }

    private org.springframework.context.ConfigurableApplicationContext start(
            Neo4jContainer<?> db, String profile, String password, String id) {
        String[] settings = profile.equals("demo")
                ? new String[] {"--spring.neo4j.uri=" + db.getBoltUrl(),
                    "--spring.neo4j.authentication.password=" + password, "--DEMO_DATASTORE_ID=" + id}
                : new String[] {"--IMPORT_NEO4J_URI=" + db.getBoltUrl(), "--IMPORT_NEO4J_USERNAME=neo4j",
                    "--IMPORT_NEO4J_PASSWORD=" + password, "--IMPORT_DATASTORE_ID=" + id};
        var args = new java.util.ArrayList<>(List.of(settings));
        args.add("--server.port=0");
        args.add("--spring.profiles.active=" + profile);
        return app().run(args.toArray(String[]::new));
    }

    private void assertRejectedWithoutChanges(Neo4jContainer<?> db, String profile, String password, String id) {
        try (var driver = GraphDatabase.driver(db.getBoltUrl(), AuthTokens.basic("neo4j", password));
             var session = driver.session()) {
            var before = session.run("MATCH (n) RETURN labels(n),properties(n) ORDER BY elementId(n)").list();
            var schema = session.run("SHOW CONSTRAINTS YIELD name RETURN name ORDER BY name").list();
            assertThatThrownBy(() -> {
                try (var unexpected = start(db, profile, password, id)) {
                    throw new AssertionError("Unexpected startup");
                }
            }).hasStackTraceContaining(id.length() == 36 ? "Datastore identity mismatch" : "Valid datastore instance identity required");
            assertThat(session.run("MATCH (n) RETURN labels(n),properties(n) ORDER BY elementId(n)").list()).isEqualTo(before);
            assertThat(session.run("SHOW CONSTRAINTS YIELD name RETURN name ORDER BY name").list()).isEqualTo(schema);
        }
    }

    private void actor(String subject) {
        SecurityContextHolder.getContext().setAuthentication(UsernamePasswordAuthenticationToken.authenticated(
                "test-issuer:" + subject, null, List.of(new SimpleGrantedAuthority("DATASET_INTERNAL"))));
    }
}
