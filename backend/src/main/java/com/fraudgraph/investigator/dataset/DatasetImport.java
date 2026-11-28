package com.fraudgraph.investigator.dataset;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.neo4j.driver.AccessMode;
import org.neo4j.driver.Driver;
import org.neo4j.driver.SessionConfig;
import org.neo4j.driver.TransactionConfig;
import org.neo4j.driver.TransactionContext;
import org.neo4j.driver.exceptions.Neo4jException;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;

@Service
@Profile("import")
class DatasetImport {
    private static final int MAX_DATASETS_AND_TOMBSTONES = 100;
    private static final TransactionConfig DEADLINE = TransactionConfig.builder()
            .withTimeout(Duration.ofSeconds(10)).build();
    private final Driver driver;

    DatasetImport(Driver driver, DatasetFoundation foundation) {
        this.driver = driver;
    }

    UUID createDataset() {
        UUID id = UUID.randomUUID();
        write(tx -> {
            // Serialize quota accounting across API processes using the single verified marker.
            tx.run("MATCH (m:FraudGraphDatastoreIdentity) SET m.datasetQuotaLock=randomUUID() RETURN m.instanceId")
                    .single();
            if (tx.run("MATCH (d:Dataset) RETURN count(d)").single().get(0).asLong() >= MAX_DATASETS_AND_TOMBSTONES) {
                throw new IllegalArgumentException("Synthetic datastore quota reached");
            }
            tx.run("""
                    CREATE (:Dataset {datasetId:$dataset, ownerActorKey:$actor,
                        lifecycleState:'ACTIVE', createdAt:datetime()})
                    """, scope(id)).consume();
            return null;
        });
        return id;
    }

    CanonicalDataset.Validation validate(UUID dataset, byte[] bytes) {
        requireActive(dataset);
        var result = CanonicalDataset.parse(bytes).validation();
        requireActive(dataset);
        return result;
    }

    UUID publish(UUID dataset, String namespace, byte[] bytes, String digest, String mapping, String contract) {
        return publish(dataset, namespace, bytes, digest, mapping, contract, () -> {});
    }

    UUID publish(UUID dataset, String namespace, byte[] bytes, String digest, String mapping, String contract,
                 Runnable afterLock) {
        requireActive(dataset);
        var parsed = CanonicalDataset.parse(bytes);
        if (parsed.validation().digest() == null || !parsed.validation().digest().equals(digest)
                || !CanonicalDataset.MAPPING.equals(mapping) || !CanonicalDataset.CONTRACT.equals(contract)
                || namespace == null || !namespace.matches("[A-Za-z0-9][A-Za-z0-9._-]{0,63}")) {
            throw new IllegalArgumentException("Invalid import or validation receipt");
        }
        var params = new HashMap<>(scope(dataset));
        params.putAll(Map.of("namespace", namespace, "digest", digest, "mapping", mapping,
                "contract", contract, "version", UUID.randomUUID().toString(), "rows", graphRows(parsed)));
        return write(tx -> {
            if (!lock(tx, params).equals("ACTIVE")) {
                throw new Unavailable();
            }
            afterLock.run();
            var prior = tx.run("""
                    MATCH (a:ImportAttempt {datasetId:$dataset, namespaceKey:$namespace, contentDigest:$digest,
                        mappingDigest:$mapping, contractVersion:$contract, state:'PUBLISHED'})
                    RETURN a.versionId
                    """, params).list();
            if (!prior.isEmpty()) {
                return UUID.fromString(prior.getFirst().get(0).asString());
            }
            if (tx.run("""
                    MATCH (v:DatasetVersion {datasetId:$dataset})
                    RETURN count(v)
                    """, params).single().get(0).asLong() >= 10) {
                throw new IllegalArgumentException("Dataset version limit reached");
            }
            tx.run("""
                    MATCH (d:Dataset {datasetId:$dataset})
                    CREATE (v:DatasetVersion {datasetId:$dataset, versionId:$version, contractVersion:$contract,
                        contentDigest:$digest, mappingDigest:$mapping, state:'PUBLISHED', createdAt:datetime()})
                    CREATE (d)-[:HAS_VERSION {datasetId:$dataset, versionId:$version}]->(v)
                    CREATE (:ImportAttempt {datasetId:$dataset, namespaceKey:$namespace, contentDigest:$digest,
                        mappingDigest:$mapping, contractVersion:$contract, versionId:$version, state:'PUBLISHED',
                        requestedBy:$actor, createdAt:datetime()})
                    MERGE (:SourceNamespace {datasetId:$dataset, namespaceKey:$namespace, normalizationVersion:'1'})
                    WITH v
                    UNWIND $rows AS row
                    MERGE (e:Event {datasetId:$dataset, versionId:$version, namespaceKey:$namespace,
                        externalEventId:row.event_id})
                    ON CREATE SET e.observedAt=datetime(row.timestamp), e.eventType=row.event_type,
                        e.rewardMinor=row.reward_amount, e.payoutMinor=row.payout_amount,
                        e.currency=row.currency, e.status=row.status, e.fraudFlag=row.fraud_flag
                    MERGE (v)-[:CONTAINS_EVENT {datasetId:$dataset, versionId:$version}]->(e)
                    MERGE (a:Account {datasetId:$dataset, namespaceKey:$namespace, externalId:row.account_id})
                    MERGE (a)-[:INITIATED {datasetId:$dataset, versionId:$version}]->(e)
                    FOREACH (identity IN row.identifiers |
                        MERGE (i:Identifier {datasetId:$dataset, namespaceKey:$namespace,
                            kind:identity.field, normalizedValue:identity.value})
                        ON CREATE SET i.normalizationVersion='1'
                        MERGE (e)-[:OBSERVED_IDENTIFIER {datasetId:$dataset, versionId:$version}]->(i))
                    FOREACH (observation IN row.observations |
                        CREATE (o:SourceObservation {datasetId:$dataset, versionId:$version, namespaceKey:$namespace,
                            recordNumber:row.record, field:observation.field, observedAt:datetime(row.timestamp),
                            contentDigest:$digest, normalizationVersion:'1'})
                        CREATE (e)-[:SUPPORTED_BY {datasetId:$dataset, versionId:$version}]->(o))
                    """, params).consume();
            return UUID.fromString((String) params.get("version"));
        });
    }

    void delete(UUID dataset) {
        delete(dataset, () -> {}, () -> {});
    }

    void delete(UUID dataset, Runnable afterRevocationLock, Runnable beforeCleanupCommit) {
        var params = scope(dataset);
        write(tx -> {
            if (lock(tx, params).equals("ACTIVE")) {
                afterRevocationLock.run();
                tx.run("MATCH (d:Dataset {datasetId:$dataset}) SET d.lifecycleState='DELETING'", params).consume();
            }
            return null;
        });
        write(tx -> {
            if (lock(tx, params).equals("DELETING")) {
                tx.run("""
                        MATCH (n {datasetId:$dataset})
                        WHERE n:DatasetVersion OR n:Event OR n:SourceNamespace OR n:Account
                            OR n:Identifier OR n:SourceObservation OR n:ImportAttempt
                        DETACH DELETE n
                        """, params).consume();
                tx.run("""
                        MATCH (d:Dataset {datasetId:$dataset})
                        SET d.lifecycleState='DELETED', d.deletedAt=datetime()
                        """, params).consume();
                beforeCleanupCommit.run();
            }
            return null;
        });
    }

    private static String lock(TransactionContext tx, Map<String, Object> params) {
        var acquired = tx.run("""
                MATCH (d:Dataset {datasetId:$dataset, ownerActorKey:$actor})
                SET d.lifecycleLock=randomUUID()
                RETURN d.datasetId
                """, params).list();
        if (acquired.isEmpty()) {
            throw new Unavailable();
        }
        // Read lifecycle in a separate statement after acquiring the write lock.
        return tx.run("""
                MATCH (d:Dataset {datasetId:$dataset, ownerActorKey:$actor})
                RETURN d.lifecycleState
                """, params).list().stream().findFirst().orElseThrow(Unavailable::new).get(0).asString();
    }

    private void requireActive(UUID id) {
        try (var session = driver.session(SessionConfig.builder().withDefaultAccessMode(AccessMode.READ).build())) {
            var rows = session.run("""
                    MATCH (d:Dataset {datasetId:$dataset, ownerActorKey:$actor, lifecycleState:'ACTIVE'})
                    RETURN d.datasetId
                    """, scope(id), DEADLINE).list();
            if (rows.isEmpty()) {
                throw new Unavailable();
            }
        } catch (Neo4jException failure) {
            throw new IllegalStateException("Dataset operation failed");
        }
    }

    private <T> T write(org.neo4j.driver.TransactionCallback<T> action) {
        try (var session = driver.session()) {
            return session.executeWrite(action, DEADLINE);
        } catch (Neo4jException failure) {
            throw new IllegalStateException("Dataset operation failed");
        }
    }

    private static Map<String, Object> scope(UUID dataset) {
        return Map.of("dataset", dataset.toString(), "actor", DatasetFoundation.actorKey());
    }

    private static java.util.List<Map<String, Object>> graphRows(CanonicalDataset.Parsed parsed) {
        return parsed.rows().stream().map(source -> {
            var event = source.event();
            Map<String, Object> fields = new HashMap<>();
            fields.put("account_id", event.accountId());
            fields.put("event_id", event.eventId());
            fields.put("timestamp", event.timestamp().toString());
            fields.put("event_type", event.type().name());
            fields.put("campaign_id", event.campaignId());
            fields.put("device_id", event.deviceId());
            fields.put("ip_token", event.ipToken());
            fields.put("beneficiary_id", event.beneficiaryId());
            fields.put("reward_amount", event.rewardMinor());
            fields.put("payout_amount", event.payoutMinor());
            fields.put("currency", event.currency());
            fields.put("status", event.status().name());
            fields.put("fraud_flag", event.fraudFlag());
            var observations = new ArrayList<Map<String, Object>>();
            var identifiers = new ArrayList<Map<String, Object>>();
            fields.forEach((field, value) -> {
                if (value != null && !(field.equals("status") && value.equals("UNKNOWN"))) {
                    var item = Map.of("field", (Object) field, "value", value);
                    observations.add(item);
                    if (java.util.Set.of("campaign_id", "device_id", "ip_token", "beneficiary_id").contains(field)) {
                        identifiers.add(item);
                    }
                }
            });
            fields.put("record", source.recordNumber());
            fields.put("observations", observations);
            fields.put("identifiers", identifiers);
            return fields;
        }).toList();
    }

    static final class Unavailable extends RuntimeException {}
}
