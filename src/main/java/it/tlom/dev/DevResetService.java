package it.tlom.dev;

import io.quarkus.arc.profile.IfBuildProfile;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.transaction.Transactional;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import it.tlom.shared.ApiException;
import jakarta.ws.rs.core.Response;

/**
 * Development helper: empties every table except the Flyway history.
 * Removable as a whole (this package plus the tlom.dev-tools.enabled property) once the game has real data.
 */
@IfBuildProfile(anyOf = {"dev", "test"})
@ApplicationScoped
public class DevResetService {
    private static final String TRUNCATE = """
            truncate table party_goal_occurrence, party_campaign_goal, party_campaign_mission, party_campaign,
                           party_purchase, party_ledger_entry, party_membership, parties,
                           challenge_run, goal_occurrence, package_installation, ledger_entry, purchase, players
            restart identity cascade
            """;

    @ConfigProperty(name = "tlom.dev-tools.enabled", defaultValue = "false") boolean enabled;
    @PersistenceContext EntityManager entityManager;

    @Transactional
    public void resetEverything() {
        if (!enabled)
            throw new ApiException(Response.Status.NOT_FOUND, "DEV_TOOLS_DISABLED");
        entityManager.createNativeQuery(TRUNCATE).executeUpdate();
        entityManager.clear();
    }
}
