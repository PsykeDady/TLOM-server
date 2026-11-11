package it.tlom.player;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.persistence.PersistenceContext;

@ApplicationScoped
public class PlayerRepository {
    @PersistenceContext EntityManager entityManager;

    public Player find(String id) {
        var entity = entityManager.find(PlayerEntity.class, id);
        return entity == null ? null : entity.toModel();
    }

    public Player findByAuthenticationIdentity(String issuer, String subject) {
        return entityManager.createQuery("from PlayerEntity where authenticationIssuer = :issuer and authenticationSubject = :subject", PlayerEntity.class)
                .setParameter("issuer", issuer)
                .setParameter("subject", subject)
                .getResultStream()
                .findFirst()
                .map(PlayerEntity::toModel)
                .orElse(null);
    }

    public void createIfMissing(Player player, String issuer, String subject) {
        entityManager.createNativeQuery("""
                insert into players (id, auth_issuer, auth_subject, display_name, locale, avatar_body, avatar_eyes, avatar_top, avatar_hair, revision)
                values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                on conflict do nothing
                """)
                .setParameter(1, player.id())
                .setParameter(2, issuer)
                .setParameter(3, subject)
                .setParameter(4, player.displayName())
                .setParameter(5, player.locale())
                .setParameter(6, player.avatar().body())
                .setParameter(7, player.avatar().eyes())
                .setParameter(8, player.avatar().top())
                .setParameter(9, player.avatar().hair())
                .setParameter(10, player.revision())
                .executeUpdate();
    }

    public void lock(String id) {
        entityManager.find(PlayerEntity.class, id, LockModeType.PESSIMISTIC_WRITE);
    }
}