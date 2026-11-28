package com.fraudgraph.investigator.config;

import java.time.Duration;
import org.neo4j.driver.Driver;
import org.neo4j.driver.TransactionConfig;
import org.neo4j.driver.exceptions.Neo4jException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.stereotype.Component;

@Component
public final class DatastoreIdentity {
    public DatastoreIdentity(Driver driver, Environment environment,
                             @Value("${fraudgraph.datastore.instance-id:}") String instanceId) {
        String role = environment.acceptsProfiles(Profiles.of("import")) ? "import" : "demo";
        if (!validId(instanceId)) {
            throw new IllegalStateException("Valid datastore instance identity required");
        }
        try (var session = driver.session()) {
            var markers = session.run("""
                    MATCH (identity:FraudGraphDatastoreIdentity)
                    RETURN identity.role = $role AND identity.instanceId = $id AS matches
                    LIMIT 2
                    """, java.util.Map.of("role", role, "id", instanceId),
                    TransactionConfig.builder().withTimeout(Duration.ofSeconds(10)).build()).list();
            if (markers.size() != 1 || !markers.getFirst().get("matches").asBoolean(false)) {
                throw new IllegalStateException("Datastore identity mismatch");
            }
        } catch (Neo4jException failure) {
            throw new IllegalStateException("Datastore identity verification failed");
        }
    }

    private static boolean validId(String value) {
        return value.matches("[0-9a-f]{8}-[0-9a-f]{4}-[1-8][0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}");
    }
}
