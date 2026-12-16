package it.tlom.player;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;

@ApplicationScoped
public class PlayerResetService {
    @Inject PlayerService playerService;
    @Inject PlayerResetRepository repository;

    /**
     * Wipes the progress of the current player. The identity row and the profile stay, so the account keeps working.
     */
    @Transactional
    public void resetCurrentPlayer() {
        var player = playerService.currentPlayer();
        playerService.lockCurrentPlayer();
        repository.deleteProgress(player.id());
    }
}
