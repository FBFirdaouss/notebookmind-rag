package com.notebookmind.security.auth;

import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.Optional;

/**
 * Operations atomiques sur les refresh tokens.
 *
 * <p>La rotation doit etre atomique : deux requetes concurrentes avec le meme token ne
 * doivent pas pouvoir en obtenir deux nouveaux. {@code findAndModify} garantit qu'une seule
 * requete reussit a marquer le token comme revoque.</p>
 */
@Component
public class RefreshTokenStore {

    private final RefreshTokenRepository repository;
    private final MongoTemplate mongoTemplate;

    public RefreshTokenStore(RefreshTokenRepository repository, MongoTemplate mongoTemplate) {
        this.repository = repository;
        this.mongoTemplate = mongoTemplate;
    }

    public RefreshToken save(RefreshToken token) {
        return repository.save(token);
    }

    public Optional<RefreshToken> findByHash(String tokenHash) {
        return repository.findByTokenHash(tokenHash);
    }

    /**
     * Revoque le token uniquement s'il est encore actif.
     *
     * @return le token revoque, ou vide si un autre appel l'a deja consomme
     */
    public Optional<RefreshToken> revokeIfActive(String tokenHash, Instant now) {
        Query query = Query.query(Criteria.where("tokenHash").is(tokenHash)
                .and("revokedAt").isNull()
                .and("expiresAt").gt(now));
        Update update = new Update().set("revokedAt", now);
        return Optional.ofNullable(mongoTemplate.findAndModify(
                query,
                update,
                FindAndModifyOptions.options().returnNew(true),
                RefreshToken.class));
    }

    /**
     * Revoque toutes les sessions d'un utilisateur (detection de reutilisation de token,
     * desactivation de compte, changement de mot de passe).
     */
    public void revokeAllActive(String userId, Instant now) {
        Query query = Query.query(Criteria.where("userId").is(userId).and("revokedAt").isNull());
        mongoTemplate.updateMulti(query, new Update().set("revokedAt", now), RefreshToken.class);
    }
}
