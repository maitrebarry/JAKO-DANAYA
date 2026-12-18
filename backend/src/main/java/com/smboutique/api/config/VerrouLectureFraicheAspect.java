package com.smboutique.api.config;

import jakarta.persistence.EntityManager;
import org.aspectj.lang.annotation.AfterReturning;
import org.aspectj.lang.annotation.Aspect;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.Optional;

/**
 * Relit en base tout élément verrouillé par findByIdForUpdate. Si l'élément avait déjà été lu plus tôt
 * dans la même opération, Hibernate pose bien le verrou mais rend l'ancienne valeur en mémoire : deux
 * ventes simultanées s'écrasaient alors l'une l'autre (stock ou solde de caisse faux).
 */
@Aspect
@Component
public class VerrouLectureFraicheAspect {

    private final EntityManager entityManager;

    public VerrouLectureFraicheAspect(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    @AfterReturning(pointcut = "execution(java.util.Optional com.smboutique.api.repository.*.findByIdForUpdate(..))", returning = "resultat")
    public void relire(Optional<?> resultat) {
        if (resultat == null || resultat.isEmpty() || !TransactionSynchronizationManager.isActualTransactionActive()) return;
        // Les modifications déjà faites par l'opération en cours sont enregistrées avant la relecture.
        entityManager.flush();
        entityManager.refresh(resultat.get());
    }
}
