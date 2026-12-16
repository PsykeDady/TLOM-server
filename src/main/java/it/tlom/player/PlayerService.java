package it.tlom.player;

import io.quarkus.security.identity.SecurityIdentity;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.ws.rs.core.Response;

@ApplicationScoped
public class PlayerService {
    @Inject PlayerIdentityService identityService;
    @Inject PlayerRepository repository;
    @Inject SecurityIdentity securityIdentity;

    public Player currentPlayer() {
        return identityService.currentPlayer();
    }

    public void lockCurrentPlayer() {
        repository.lock(currentPlayer().id());
    }

    public Player updateCurrentPlayerAvatar(Player.Avatar avatar) {
        if (avatar == null || isBlank(avatar.body()) || isBlank(avatar.eyes()) || isBlank(avatar.top())
            || isBlank(avatar.hair()) || isBlank(avatar.hairStyle()) || isBlank(avatar.faceHair())
            || isBlank(avatar.hairColor()) || isBlank(avatar.skin()) || isBlank(avatar.hat()) || isBlank(avatar.lower())
            || isBlank(avatar.shoes()) || isBlank(avatar.weapon())) {
            throw new it.tlom.shared.ApiException(Response.Status.BAD_REQUEST, "INVALID_AVATAR_REQUEST");
        }
        if ("hair-pink".equals(avatar.hairColor())
            && !(securityIdentity.hasRole("premium-avatar") || securityIdentity.hasRole("admin"))) {
            throw new it.tlom.shared.ApiException(Response.Status.FORBIDDEN, "AVATAR_ASSET_NOT_ACCESSIBLE");
        }
        Player current = identityService.currentPlayer();
        repository.updateAvatar(current.id(), avatar);
        return repository.find(current.id());
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
