package com.smboutique.api.model;

import jakarta.persistence.*;
import lombok.Data;
import java.time.LocalDateTime;

@Entity
@Data
@Table(name = "reception", indexes = {
        @Index(name = "idx_reception_id_commande_fournisseur", columnList = "id_commande_fournisseur"),
        @Index(name = "idx_reception_id_boutique", columnList = "id_boutique")
})
@EntityListeners(org.springframework.data.jpa.domain.support.AuditingEntityListener.class)
public class Reception {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id_reception")
    private Long id;

    @ManyToOne
    @JoinColumn(name = "id_commande_fournisseur")
    private CommandeFournisseur commandeFournisseur;

    @ManyToOne
    @JoinColumn(name = "id_boutique")
    private Boutique boutique;

    @Column(name = "date_reception")
    private LocalDateTime dateReception;

    @Column(name = "recept_ref")
    private String reference;

    // Cancellation metadata
    @Column(name = "annule")
    private Boolean annule = false;

    @Column(name = "annule_at")
    private LocalDateTime annuleAt;

    @Column(name = "annule_par")
    private Long annulePar;

    @Column(name = "annule_reason")
    private String annuleReason;

    /** Utilisateur qui a enregistré ce document ; vide pour les anciens. */
    @org.springframework.data.annotation.CreatedBy
    @Column(name = "cree_par", updatable = false)
    @com.fasterxml.jackson.annotation.JsonIgnore
    private Long creePar;
}
