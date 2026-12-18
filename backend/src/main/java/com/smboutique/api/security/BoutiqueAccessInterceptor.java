package com.smboutique.api.security;

import com.smboutique.api.model.Utilisateur;
import com.smboutique.api.repository.UtilisateurRepository;
import jakarta.persistence.EntityManager;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.HandlerMapping;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Refuse (403) toute requête qui désigne, dans son adresse, une donnée d'une autre boutique :
 * /api/ventes/{id}, /boutique/{boutiqueId}, ?boutiqueId=, ?shopId=, ?magasinId=...
 * Le superadmin n'est pas limité. Les données envoyées dans le corps de la requête et les listes
 * restent contrôlées par chaque contrôleur.
 */
@Component
public class BoutiqueAccessInterceptor implements HandlerInterceptor {

    private static final Logger logger = LoggerFactory.getLogger(BoutiqueAccessInterceptor.class);

    private static final String PAR_BOUTIQUE_OU_UTILISATEUR =
            "select coalesce(b.id, ub.id) from %s e left join e.boutique b left join e.utilisateur u left join u.boutique ub where e.id = :id";

    /** Requête donnant la boutique propriétaire, par ressource d'API. */
    private static final Map<String, String> OWNER_QUERIES = Map.ofEntries(
            Map.entry("ventes", String.format(PAR_BOUTIQUE_OU_UTILISATEUR, "Vente")),
            Map.entry("commandes-clients", String.format(PAR_BOUTIQUE_OU_UTILISATEUR, "CommandeClient")),
            Map.entry("commandes-fournisseurs", String.format(PAR_BOUTIQUE_OU_UTILISATEUR, "CommandeFournisseur")),
            Map.entry("inventaires", String.format(PAR_BOUTIQUE_OU_UTILISATEUR, "Inventaire")),
            Map.entry("mouvements", String.format(PAR_BOUTIQUE_OU_UTILISATEUR, "Mouvement")),
            Map.entry("livraisons", "select coalesce(b.id, ub.id) from Livraison e left join e.commandeClient c"
                    + " left join c.boutique b left join c.utilisateur u left join u.boutique ub where e.id = :id"),
            Map.entry("paiements-clients", "select coalesce(b.id, ub.id) from PaiementClient e left join e.commandeClient c"
                    + " left join c.boutique b left join c.utilisateur u left join u.boutique ub where e.id = :id"),
            Map.entry("paiements", "select coalesce(b.id, ub.id) from Paiement e left join e.commandeFournisseur c"
                    + " left join c.boutique b left join c.utilisateur u left join u.boutique ub where e.id = :id"),
            Map.entry("receptions", "select coalesce(b.id, cb.id) from Reception e left join e.boutique b"
                    + " left join e.commandeFournisseur c left join c.boutique cb where e.id = :id"),
            Map.entry("stocks", "select coalesce(b.id, mb.id) from Stock e left join e.boutique b"
                    + " left join e.magasin m left join m.boutique mb where e.id = :id"),
            Map.entry("utilisation-pertes", "select coalesce(b.id, mb.id, vb.id, ub.id) from UtilisationPertes e left join e.boutique b"
                    + " left join e.magasin m left join m.boutique mb left join Mouvement v on v.id = e.mouvementId"
                    + " left join v.boutique vb left join v.utilisateur u left join u.boutique ub where e.id = :id"),
            Map.entry("caisses", "select b.id from Caisse e left join e.boutique b where e.id = :id"),
            Map.entry("magasins", "select b.id from Magasin e left join e.boutique b where e.id = :id"),
            Map.entry("configuration-marge", "select b.id from ConfigurationMarge e left join e.boutique b where e.id = :id"),
            Map.entry("depenses", "select e.boutiqueId from Depense e where e.id = :id"),
            Map.entry("caisse-transactions", "select e.boutiqueId from CaisseTransaction e where e.id = :id"));

    private static final Map<String, String> DOCUMENT_TYPES = Map.of(
            "vente", "ventes",
            "reception", "receptions",
            "inventaire", "inventaires",
            "commande-fournisseur", "commandes-fournisseurs",
            "commande-client", "commandes-clients",
            "caisse", "caisse-transactions");

    /** /api/{ressource}/{variable} : la première variable désigne l'élément demandé. */
    private static final Pattern RESOURCE = Pattern.compile("^/api/([a-z-]+)/\\{(\\w+)}(/.*)?$");

    private final EntityManager entityManager;
    private final UtilisateurRepository utilisateurRepository;

    public BoutiqueAccessInterceptor(EntityManager entityManager, UtilisateurRepository utilisateurRepository) {
        this.entityManager = entityManager;
        this.utilisateurRepository = utilisateurRepository;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws Exception {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated() || auth instanceof AnonymousAuthenticationToken) return true;

        // Chargé seulement si la requête désigne réellement une donnée à contrôler.
        CurrentUser current = new CurrentUser(auth.getName());
        if (isAllowed(request, current)) return true;

        logger.warn("Accès refusé (autre boutique) : utilisateur id={} {} {}", current.id(), request.getMethod(), request.getRequestURI());
        response.setStatus(HttpServletResponse.SC_FORBIDDEN);
        response.setContentType("application/json;charset=UTF-8");
        response.getWriter().write("{\"error\":\"Accès refusé : cette donnée appartient à une autre boutique\"}");
        return false;
    }

    private boolean isAllowed(HttpServletRequest request, CurrentUser current) {
        for (String name : List.of("boutiqueId", "boutique", "shopId")) {
            Long id = toLong(request.getParameter(name));
            if (id != null && !current.canAccess(id)) return false;
        }
        Long magasinId = toLong(request.getParameter("magasinId"));
        if (magasinId != null && !ownsEntity("magasins", magasinId, current)) return false;

        Object patternAttr = request.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE);
        if (patternAttr == null) return true;
        String pattern = patternAttr.toString();
        @SuppressWarnings("unchecked")
        Map<String, String> vars = (Map<String, String>) request.getAttribute(HandlerMapping.URI_TEMPLATE_VARIABLES_ATTRIBUTE);
        if (vars == null || vars.isEmpty()) return true;

        Long boutiqueId = toLong(vars.get("boutiqueId"));
        if (boutiqueId != null && !current.canAccess(boutiqueId)) return false;

        if (pattern.startsWith("/api/dashboard/shop/{id}") || pattern.startsWith("/api/dashboard/shops/{id}")) {
            Long shopId = toLong(vars.get("id"));
            return shopId == null || current.canAccess(shopId);
        }
        if (pattern.startsWith("/api/documents/{type}/{id}")) {
            String resource = DOCUMENT_TYPES.get(String.valueOf(vars.get("type")).toLowerCase(Locale.ROOT));
            return resource == null || ownsEntity(resource, toLong(vars.get("id")), current);
        }
        if (pattern.startsWith("/api/receptions/commande/{commandeId}")) {
            return ownsEntity("commandes-fournisseurs", toLong(vars.get("commandeId")), current);
        }
        if (pattern.startsWith("/api/utilisation-pertes/mouvement/{mouvementId}")) {
            return ownsEntity("mouvements", toLong(vars.get("mouvementId")), current);
        }

        Matcher m = RESOURCE.matcher(pattern);
        // /api/caisses/{reference}/movements utilise une référence : contrôlé par son contrôleur.
        if (!m.matches() || "reference".equals(m.group(2))) return true;
        Long id = toLong(vars.get(m.group(2)));
        return "produits".equals(m.group(1)) ? ownsProduit(id, current) : ownsEntity(m.group(1), id, current);
    }

    private boolean ownsEntity(String resource, Long id, CurrentUser current) {
        String query = OWNER_QUERIES.get(resource);
        if (query == null || id == null || current.isSuperAdmin()) return true;
        List<Long> owners = entityManager.createQuery(query, Long.class).setParameter("id", id).getResultList();
        // Élément inexistant : laisser le contrôleur répondre 404.
        return owners.isEmpty() || current.canAccess(owners.get(0));
    }

    /** Un produit n'a pas de boutique directe : il appartient à celles qui en ont un stock. */
    private boolean ownsProduit(Long id, CurrentUser current) {
        if (id == null || current.isSuperAdmin()) return true;
        List<Long> owners = entityManager.createQuery("select coalesce(b.id, mb.id) from Stock s left join s.boutique b"
                + " left join s.magasin m left join m.boutique mb where s.produit.id = :id", Long.class)
                .setParameter("id", id).getResultList();
        return owners.isEmpty() || owners.stream().anyMatch(current::canAccess);
    }

    private static Long toLong(String value) {
        if (value == null || value.isBlank()) return null;
        try {
            return Long.valueOf(value.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private final class CurrentUser {
        private final String email;
        private Utilisateur user;
        private boolean loaded;

        CurrentUser(String email) {
            this.email = email;
        }

        private Utilisateur get() {
            if (!loaded) {
                user = email == null ? null : utilisateurRepository.findByEmailIgnoreCase(email).orElse(null);
                loaded = true;
            }
            return user;
        }

        Long id() {
            return get() == null ? null : get().getId();
        }

        boolean isSuperAdmin() {
            return BoutiqueAccess.isSuperAdmin(get());
        }

        boolean canAccess(Long boutiqueId) {
            return BoutiqueAccess.canAccess(get(), boutiqueId);
        }
    }
}
