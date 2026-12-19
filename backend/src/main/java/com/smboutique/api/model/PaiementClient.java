package com.smboutique.api.model;

import jakarta.persistence.*;
import lombok.Data;
import java.time.LocalDateTime;

@Entity
@Data
@Table(name = "paiement_client", indexes = {
        @Index(name = "idx_paiement_client_id_comnd_client", columnList = "id_comnd_client")
})
@EntityListeners(org.springframework.data.jpa.domain.support.AuditingEntityListener.class)
public class PaiementClient {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id_paie_client")
    private Long id;

    @Column(name = "montant_paye")
    private Integer montantPaye;

    @Column(name = "date_paie")
    private LocalDateTime datePaie;

    @Column(name = "paie_reference")
    private String reference;

    @ManyToOne
    @JoinColumn(name = "id_comnd_client")
    private CommandeClient commandeClient;

    @Column(name = "reference_caisse")
    private String referenceCaisse;

    // Cancellation metadata
    @Column(name = "annule")
    private Boolean annule = false;

    @Column(name = "annule_at")
    private java.time.LocalDateTime annuleAt;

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
