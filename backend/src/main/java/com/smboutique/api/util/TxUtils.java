package com.smboutique.api.util;

import org.springframework.transaction.NoTransactionException;
import org.springframework.transaction.interceptor.TransactionAspectSupport;

public final class TxUtils {

    private TxUtils() {}

    /**
     * À appeler avant de renvoyer une réponse d'erreur depuis une méthode @Transactional : sans cela,
     * l'exception étant interceptée, les écritures déjà faites seraient enregistrées quand même.
     */
    public static void annulerTransaction() {
        try {
            TransactionAspectSupport.currentTransactionStatus().setRollbackOnly();
        } catch (NoTransactionException ignored) {
            // appel hors transaction : rien à annuler
        }
    }
}
