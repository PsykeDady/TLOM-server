package it.tlom.player;

import io.quarkus.runtime.LaunchMode;
import io.quarkus.security.identity.SecurityIdentity;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;
import jakarta.ws.rs.NotAuthorizedException;
import org.eclipse.microprofile.jwt.JsonWebToken;

@ApplicationScoped
public class PlayerIdentityService {
    private static final String TEST_ISSUER = "https://test.tlom.local/realms/tlom";

    @Inject SecurityIdentity securityIdentity;
    @Inject PlayerRepository repository;

    @Transactional
    public Player currentPlayer() {
        if (securityIdentity.isAnonymous())
            throw new NotAuthorizedException("Bearer");
        String subject = securityIdentity.getPrincipal().getName();
        String issuer = issuer();
        var player = repository.findByAuthenticationIdentity(issuer, subject);
        if (player != null)
            return player;

        var provisioned = new Player(playerId(issuer, subject), displayName(), "it",
            new Player.Avatar("body-farmer", "eyes-brown", "top-farmer", "hair-short", "hair-short", "face-clean",
                "hair-brown", "skin-medium", "hat-none", "lower-farmer", "shoes-brown", "weapon-none"),
            "1");
        repository.createIfMissing(provisioned, issuer, subject);
        return repository.findByAuthenticationIdentity(issuer, subject);
    }

    private String issuer() {
        if (securityIdentity.getPrincipal() instanceof JsonWebToken token && token.getIssuer() != null)
            return token.getIssuer();
        if (LaunchMode.current() == LaunchMode.TEST)
            return TEST_ISSUER;
        throw new NotAuthorizedException("Bearer");
    }

    private String displayName() {
        if (securityIdentity.getPrincipal() instanceof JsonWebToken token) {
            var preferredUsername = token.getClaim("preferred_username");
            if (preferredUsername != null && !preferredUsername.toString().isBlank())
                return preferredUsername.toString();
        }
        return securityIdentity.getPrincipal().getName();
    }

    private static String playerId(String issuer, String subject) {
        return "player-" + UUID.nameUUIDFromBytes((issuer + "\u0000" + subject).getBytes(StandardCharsets.UTF_8));
    }
}
