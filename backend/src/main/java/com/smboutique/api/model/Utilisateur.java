package com.smboutique.api.model;

import jakarta.persistence.*;
import lombok.Data;
import lombok.ToString;
import java.time.LocalDateTime;
import java.util.Set;

@Entity
@Data
@ToString(exclude = {"roles", "permissions", "boutiqueChoisie"})
@Table(name = "utilisateur")
public class Utilisateur {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id_utilisateur")
    private Long id;

    @Column(name = "nom_utilisateur")
    private String nom;

    @Column(name = "prenom_utilisateur")
    private String prenom;

    @Column(name = "Contact_utilisateur")
    private String contact;

    // Transient field to receive country code from frontend when creating/updating phone
    @Transient
    private String codePays;

    private String email;

    @Column(name = "psedeau_utilisateur")
    private String pseudo;

    @Column(name = "mot_de_passe_utilisateur")
    // Accepté en entrée (création, modification) mais jamais renvoyé par l'API.
    @com.fasterxml.jackson.annotation.JsonProperty(access = com.fasterxml.jackson.annotation.JsonProperty.Access.WRITE_ONLY)
    private String motDePasse;

    private String adresse;
    private String avatar;

    @Column(name = "last_login_at")
    private LocalDateTime lastLoginAt;

    @Column(name = "last_seen_at")
    private LocalDateTime lastSeenAt;

    @Column(name = "type_utilisateur")
    private String typeUtilisateur;

    private String statut;

    @Column(name = "reset_token")
    @com.fasterxml.jackson.annotation.JsonIgnore
    private String resetToken;

    @Column(name = "reset_token_expire")
    @com.fasterxml.jackson.annotation.JsonIgnore
    private LocalDateTime resetTokenExpire;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "boutique_id")
    private Boutique boutique;

    /** Boutique choisie par un superadmin pour la requête en cours ; jamais enregistrée. */
    @Transient
    @com.fasterxml.jackson.annotation.JsonIgnore
    @lombok.EqualsAndHashCode.Exclude
    private Boutique boutiqueChoisie;

    /** Un superadmin n'a pas de boutique à lui : seulement celle qu'il a choisie, s'il en a choisi une. */
    public Boutique getBoutique() {
        boolean superAdmin = roles != null && roles.stream().anyMatch(r -> "SUPERADMIN".equalsIgnoreCase(r.getName()));
        return superAdmin ? boutiqueChoisie : boutique;
    }

    // Utilisateur ayant créé ce compte : sert à restreindre la portée de gestion des
    // délégués (ex: un Gérant ne peut assigner des permissions qu'aux utilisateurs qu'il a lui-même créés).
    // Non sérialisé directement (getCreeParId() ci-dessous expose juste l'id) : sérialiser le proxy Hibernate
    // LAZY complet via Jackson produit un JSON corrompu (propriété interne "hibernateLazyInitializer").
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "id_createur")
    @org.hibernate.annotations.OnDelete(action = org.hibernate.annotations.OnDeleteAction.SET_NULL)
    @com.fasterxml.jackson.annotation.JsonIgnore
    private Utilisateur creePar;

    @com.fasterxml.jackson.annotation.JsonProperty("creeParId")
    public Long getCreeParId() {
        return creePar != null ? creePar.getId() : null;
    }

    @ManyToMany(fetch = FetchType.EAGER)
    @JoinTable(
        name = "utilisateur_roles",
        joinColumns = @JoinColumn(name = "utilisateur_id"),
        inverseJoinColumns = @JoinColumn(name = "role_id")
    )
    private Set<Role> roles;

    @ManyToMany(fetch = FetchType.EAGER)
    @JoinTable(
        name = "utilisateur_permissions",
        joinColumns = @JoinColumn(name = "utilisateur_id"),
        inverseJoinColumns = @JoinColumn(name = "permission_id")
    )
    private Set<Permission> permissions;
}
