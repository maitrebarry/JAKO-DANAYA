package com.smboutique.api.security;

import com.smboutique.api.model.Boutique;
import com.smboutique.api.model.Magasin;
import com.smboutique.api.model.Stock;
import com.smboutique.api.model.Utilisateur;

/** Règles communes de cloisonnement : hors superadmin, un utilisateur n'agit que sur sa boutique. */
public final class BoutiqueAccess {

    /** Identifiant qui ne correspond à aucune boutique : donne des listes vides. */
    private static final Long AUCUNE = -1L;

    private BoutiqueAccess() {}

    public static boolean isSuperAdmin(Utilisateur user) {
        return user != null && user.getRoles() != null
                && user.getRoles().stream().anyMatch(r -> "SUPERADMIN".equalsIgnoreCase(r.getName()));
    }

    public static Long boutiqueIdOf(Utilisateur user) {
        return user == null || user.getBoutique() == null ? null : user.getBoutique().getId();
    }

    public static boolean canAccess(Utilisateur user, Long boutiqueId) {
        if (isSuperAdmin(user)) return true;
        return boutiqueId != null && boutiqueId.equals(boutiqueIdOf(user));
    }

    public static boolean canAccess(Utilisateur user, Boutique boutique) {
        return canAccess(user, boutique == null ? null : boutique.getId());
    }

    public static boolean canAccess(Utilisateur user, Magasin magasin) {
        return canAccess(user, magasin == null ? null : magasin.getBoutique());
    }

    /**
     * Boutique à utiliser comme filtre de recherche : celle demandée pour un superadmin (null = toutes),
     * toujours la sienne pour les autres.
     */
    public static Long scope(Utilisateur user, Long requestedBoutiqueId) {
        if (isSuperAdmin(user)) return requestedBoutiqueId;
        Long own = boutiqueIdOf(user);
        return own != null ? own : AUCUNE;
    }

    public static Long boutiqueIdOf(Stock stock) {
        if (stock == null) return null;
        if (stock.getBoutique() != null && stock.getBoutique().getId() != null) return stock.getBoutique().getId();
        return stock.getMagasin() != null && stock.getMagasin().getBoutique() != null
                ? stock.getMagasin().getBoutique().getId() : null;
    }

    /**
     * Un produit appartient aux boutiques qui en ont un stock. À vérifier avant de lui créer un stock :
     * sinon il suffirait de rattacher le produit d'un autre à son magasin pour pouvoir le modifier.
     * Un produit encore sans stock n'appartient à personne.
     */
    public static boolean produitDeBoutique(java.util.List<Stock> stocksDuProduit, Boutique boutique) {
        if (stocksDuProduit == null || stocksDuProduit.isEmpty()) return true;
        Long id = boutique == null ? null : boutique.getId();
        return id != null && stocksDuProduit.stream().anyMatch(s -> id.equals(boutiqueIdOf(s)));
    }

    /** Vrai si le stock appartient à une autre boutique que celle attendue. */
    public static boolean isForeign(Stock stock, Long boutiqueId) {
        Long owner = boutiqueIdOf(stock);
        return owner != null && boutiqueId != null && !owner.equals(boutiqueId);
    }
}
