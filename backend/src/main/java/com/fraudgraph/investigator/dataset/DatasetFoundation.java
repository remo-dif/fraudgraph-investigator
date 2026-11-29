package com.fraudgraph.investigator.dataset;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import org.neo4j.driver.Driver;
import org.neo4j.driver.TransactionConfig;
import org.neo4j.driver.exceptions.Neo4jException;
import org.springframework.context.annotation.Profile;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Repository;

@Repository
@Profile("import")
class DatasetFoundation {
    private static final TransactionConfig DEADLINE = TransactionConfig.builder()
            .withTimeout(Duration.ofSeconds(10)).build();
    private final Driver driver;

    DatasetFoundation(Driver driver, com.fraudgraph.investigator.config.DatastoreIdentity verifiedIdentity) {
        this.driver = driver;
    }

    void initializeSchema() {
        try (var session = driver.session()) {
            var expected = java.util.List.of(
                    new Constraint("dataset_id", "Dataset", java.util.List.of("datasetId")),
                    new Constraint("dataset_version_id", "DatasetVersion", java.util.List.of("datasetId", "versionId")),
                    new Constraint("imported_event_id", "Event",
                            java.util.List.of("datasetId", "versionId", "namespaceKey", "externalEventId")),
                    new Constraint("source_namespace_id", "SourceNamespace", java.util.List.of("datasetId", "namespaceKey")),
                    new Constraint("imported_account_id", "Account", java.util.List.of("datasetId", "namespaceKey", "externalId")),
                    new Constraint("imported_identifier_id", "Identifier",
                            java.util.List.of("datasetId", "namespaceKey", "kind", "normalizedValue")),
                    new Constraint("source_observation_id", "SourceObservation",
                            java.util.List.of("datasetId", "versionId", "namespaceKey", "recordNumber", "field")),
                    new Constraint("import_attempt_id", "ImportAttempt",
                            java.util.List.of("datasetId", "namespaceKey", "contentDigest", "mappingDigest", "contractVersion")));
            for (var key : expected) {
                verifyConstraint(session, key, false);
            }
            for (var key : expected) {
                String properties = String.join(", ", key.properties().stream().map(property -> "n." + property).toList());
                session.run("CREATE CONSTRAINT " + key.name() + " IF NOT EXISTS FOR (n:" + key.label()
                        + ") REQUIRE (" + properties + ") IS UNIQUE", DEADLINE).consume();
            }
            session.run("CALL db.awaitIndexes(8)", DEADLINE).consume();
            for (var key : expected) {
                verifyConstraint(session, key, true);
            }
        } catch (Neo4jException failure) {
            throw new IllegalStateException("Dataset schema initialization failed");
        }
    }

    private static void verifyConstraint(org.neo4j.driver.Session session, Constraint key, boolean ready) {
        var rows = session.run("""
                SHOW CONSTRAINTS YIELD name, type, entityType, labelsOrTypes, properties, ownedIndex
                WHERE name = $name RETURN *
                """, Map.of("name", key.name()), DEADLINE).list();
        if (rows.isEmpty() && !ready) {
            return;
        }
        if (rows.size() != 1 || !signature(rows.getFirst(), key, "UNIQUENESS")
                || rows.getFirst().get("ownedIndex").isNull()) {
            throw new IllegalStateException("Incompatible dataset constraint: " + key.name());
        }
        if (ready) {
            var indexes = session.run("""
                    SHOW INDEXES YIELD name, type, entityType, labelsOrTypes, properties, owningConstraint, state
                    WHERE name = $index AND owningConstraint = $name AND state = 'ONLINE' RETURN *
                    """, Map.of("index", rows.getFirst().get("ownedIndex").asString(), "name", key.name()), DEADLINE).list();
            if (indexes.size() != 1 || !signature(indexes.getFirst(), key, "RANGE")) {
                throw new IllegalStateException("Dataset index unavailable: " + key.name());
            }
        }
    }

    private static boolean signature(org.neo4j.driver.Record row, Constraint key, String type) {
        return row.get("type").asString().equals(type) && row.get("entityType").asString().equals("NODE")
                && row.get("labelsOrTypes").asList(org.neo4j.driver.Value::asString).equals(java.util.List.of(key.label()))
                && row.get("properties").asList(org.neo4j.driver.Value::asString).equals(key.properties());
    }

    private record Constraint(String name, String label, java.util.List<String> properties) {}

    static Scope scope(String datasetId, String versionId) {
        return new Scope(actorKey(), required(datasetId), required(versionId));
    }

    static String actorKey() {
        var actor = SecurityContextHolder.getContext().getAuthentication();
        if (actor == null || !actor.isAuthenticated() || actor.getAuthorities().stream()
                .noneMatch(authority -> authority.getAuthority().equals("DATASET_INTERNAL"))) {
            throw new AccessDeniedException("Dataset unavailable");
        }
        return required(actor.getName());
    }

    void create(Scope scope, String contractVersion, String contentDigest, String mappingDigest, Event event) {
        create(scope, contractVersion, contentDigest, mappingDigest, event, () -> {});
    }

    void create(Scope scope, String contractVersion, String contentDigest, String mappingDigest,
                Event event, Runnable beforeCommit) {
        var parameters = new java.util.HashMap<>(parameters(scope, event.namespaceKey(), event.externalEventId()));
        parameters.putAll(Map.of("contract", required(contractVersion), "digest", digest(contentDigest),
                "mapping", digest(mappingDigest), "observed", event.observedAt().toString(),
                "type", event.type().name(), "created", Instant.now().toString()));
        try (var session = driver.session(); var tx = session.beginTransaction(DEADLINE)) {
            tx.run("""
                    MERGE (d:Dataset {datasetId: $dataset})
                    ON CREATE SET d.ownerActorKey = $actor, d.lifecycleState = 'ACTIVE',
                                  d.createdAt = datetime($created)
                    SET d.lifecycleState = d.lifecycleState
                    WITH d WHERE d.ownerActorKey = $actor AND d.lifecycleState = 'ACTIVE'
                    CREATE (v:DatasetVersion {datasetId: $dataset, versionId: $version,
                        contractVersion: $contract, contentDigest: $digest, mappingDigest: $mapping,
                        state: 'PUBLISHED', createdAt: datetime($created)})
                    CREATE (e:Event {datasetId: $dataset, versionId: $version, namespaceKey: $namespace,
                        externalEventId: $event, observedAt: datetime($observed), eventType: $type})
                    CREATE (d)-[:HAS_VERSION {datasetId: $dataset, versionId: $version}]->(v)
                    CREATE (v)-[:CONTAINS_EVENT {datasetId: $dataset, versionId: $version}]->(e)
                    RETURN v.versionId AS id
                    """, parameters).list().stream().findFirst()
                    .orElseThrow(() -> new AccessDeniedException("Dataset unavailable"));
            beforeCommit.run();
            tx.commit();
        } catch (Neo4jException failure) {
            throw new IllegalStateException("Dataset write failed");
        }
    }

    Optional<Event> find(Scope scope, String namespace, String id) {
        try (var session = driver.session(); var tx = session.beginTransaction(DEADLINE)) {
            var result = tx.run("""
                    MATCH (d:Dataset {datasetId: $dataset, ownerActorKey: $actor, lifecycleState: 'ACTIVE'})
                        -[:HAS_VERSION {datasetId: $dataset, versionId: $version}]->
                        (v:DatasetVersion {datasetId: $dataset, versionId: $version, state: 'PUBLISHED'})
                        -[:CONTAINS_EVENT {datasetId: $dataset, versionId: $version}]->
                        (e:Event {datasetId: $dataset, versionId: $version,
                            namespaceKey: $namespace, externalEventId: $event})
                    RETURN DISTINCT e.namespaceKey AS namespace, e.externalEventId AS id,
                                    e.observedAt AS observed, e.eventType AS type
                    LIMIT 1
                    """, parameters(scope, namespace, id)).list();
            tx.commit();
            return result.stream().findFirst().map(row -> new Event(row.get("namespace").asString(),
                    row.get("id").asString(), row.get("observed").asOffsetDateTime().toInstant(),
                    CsvPreviewValidator.EventType.valueOf(row.get("type").asString())));
        } catch (Neo4jException failure) {
            throw new IllegalStateException("Dataset read failed");
        }
    }

    private static Map<String, Object> parameters(Scope scope, String namespace, String id) {
        Scope current = scope(scope.datasetId, scope.versionId);
        if (!current.actor.equals(scope.actor)) {
            throw new AccessDeniedException("Dataset unavailable");
        }
        return Map.of("actor", scope.actor, "dataset", scope.datasetId, "version", scope.versionId,
                "namespace", required(namespace), "event", required(id));
    }

    private static String required(String value) {
        if (value == null || value.isBlank() || value.length() > 256
                || value.codePoints().anyMatch(Character::isISOControl)) {
            throw new IllegalArgumentException("Invalid dataset metadata");
        }
        return value;
    }

    private static String digest(String value) {
        if (!required(value).matches("[0-9a-f]{64}")) {
            throw new IllegalArgumentException("Invalid dataset metadata");
        }
        return value;
    }

    static final class Scope {
        private final String actor;
        private final String datasetId;
        private final String versionId;

        private Scope(String actor, String datasetId, String versionId) {
            this.actor = actor;
            this.datasetId = datasetId;
            this.versionId = versionId;
        }
    }

    record Event(String namespaceKey, String externalEventId, Instant observedAt, CsvPreviewValidator.EventType type) {
        Event {
            required(namespaceKey);
            required(externalEventId);
            if (observedAt == null || type == null) {
                throw new IllegalArgumentException("Invalid event metadata");
            }
        }
    }
}
