package com.smboutique.api.security;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * Boutique dans laquelle agit un superadmin, qui n'en a pas à lui : celle de l'élément qu'il modifie
 * si la requête en désigne un, sinon celle qu'il a choisie en haut de l'écran.
 */
public final class BoutiqueChoisie {

    /** En-tête envoyé par le site avec la boutique choisie. Ignoré pour tous les autres utilisateurs. */
    public static final String ENTETE = "X-Boutique-Id";
    static final String ATTRIBUT_PROPRIETAIRE = BoutiqueChoisie.class.getName() + ".proprietaire";

    private BoutiqueChoisie() {}

    public static Long courante() {
        return RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attrs
                ? de(attrs.getRequest()) : null;
    }

    static Long de(HttpServletRequest request) {
        if (request.getAttribute(ATTRIBUT_PROPRIETAIRE) instanceof Long proprietaire) return proprietaire;
        String valeur = request.getHeader(ENTETE);
        if (valeur == null || valeur.isBlank()) return null;
        try {
            return Long.valueOf(valeur.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
