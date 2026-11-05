package de.mwmrs.nexura.plugins.fixture;

import io.quarkus.security.Authenticated;
import jakarta.persistence.EntityManager;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import java.util.Map;

@Path("/api/v1/plugins/fixture/ping")
@Authenticated
@Produces(MediaType.APPLICATION_JSON)
public class FixtureResource {

    private final EntityManager entityManager;

    FixtureResource(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    @GET
    public Map<String, Object> ping() {
        Number notes = (Number) entityManager.createNativeQuery("SELECT count(*) FROM plg_fixture_note")
                .getSingleResult();
        return Map.of("pong", true, "notes", notes.longValue());
    }
}
