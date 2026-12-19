package com.smboutique.api.security;

import com.smboutique.api.model.Permission;
import com.smboutique.api.model.Role;
import com.smboutique.api.model.Utilisateur;

import java.util.Collection;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

/** Règle unique : on ne peut donner à quelqu'un que les permissions que l'on possède soi-même. */
public final class Delegation {

    /** Réservées au superadmin : jamais données d'office à un administrateur. */
    public static final Set<String> RESERVEES_SUPERADMIN = Set.of(
            "BOUTIQUE_CREER", "BOUTIQUE_MODIFIER", "BOUTIQUE_SUPPRIMER",
            "UTILISATEUR_SUPPRIMER", "VENTE_EMPLACEMENT_MODIFIER");

    private static final Set<String> TYPES_ADMIN = Set.of("ADMIN", "ADMINISTRATEUR", "PROPRIETAIRE", "OWNER");

    private Delegation() {}

    /** L'administrateur porte le rôle "ADMIN" mais le type "ADMINISTRATEUR" : les deux comptent. */
    public static boolean estAdministrateur(Utilisateur u) {
        if (u == null) return false;
        if (estTypeAdministrateur(u.getTypeUtilisateur())) return true;
        return u.getRoles() != null && u.getRoles().stream().anyMatch(r -> estTypeAdministrateur(r.getName()));
    }

    public static boolean estTypeAdministrateur(String type) {
        return type != null && TYPES_ADMIN.contains(type.trim().toUpperCase(Locale.ROOT));
    }

    /** Permissions réellement détenues : directes et héritées des rôles. */
    public static Set<Permission> effectives(Utilisateur u) {
        Set<Permission> toutes = new HashSet<>();
        if (u == null) return toutes;
        if (u.getPermissions() != null) toutes.addAll(u.getPermissions());
        toutes.addAll(parRoles(u));
        return toutes;
    }

    public static Set<Permission> parRoles(Utilisateur u) {
        Set<Permission> heritees = new HashSet<>();
        if (u != null && u.getRoles() != null) {
            for (Role r : u.getRoles()) if (r.getPermissions() != null) heritees.addAll(r.getPermissions());
        }
        return heritees;
    }

    public static Set<Long> ids(Collection<Permission> permissions) {
        return permissions == null ? Set.of() : permissions.stream().map(Permission::getId).collect(Collectors.toSet());
    }
}
