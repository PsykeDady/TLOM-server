package it.tlom.player;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

@ApplicationScoped
public class PlayerService {
    @Inject PlayerIdentityService identityService;
    @Inject PlayerRepository repository;

    public Player currentPlayer() { return identityService.currentPlayer(); }

    public void lockCurrentPlayer() { repository.lock(currentPlayer().id()); }
}