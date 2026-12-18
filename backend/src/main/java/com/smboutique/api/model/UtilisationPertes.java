package com.smboutique.api.model;

import jakarta.persistence.*;
import lombok.Data;
import java.time.LocalDate;

@Entity
@Data
@Table(name = "utilisation_pertes", indexes = {
        @Index(name = "idx_utilisation_pertes_id_article", columnList = "id_article"),
        @Index(name = "idx_utilisation_pertes_id_boutique", columnList = "id_boutique"),
        @Index(name = "idx_utilisation_pertes_id_magasin", columnList = "id_magasin")
})
public class UtilisationPertes {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id_utili_perte")
    private Long id;

    private String motif;
    private Integer quantite;
    private LocalDate date;
    private String type;

    @ManyToOne
    @JoinColumn(name = "id_article")
    private Produit produit;

    @ManyToOne
    @JoinColumn(name = "id_boutique")
    private Boutique boutique;

    @ManyToOne
    @JoinColumn(name = "id_magasin")
    private Magasin magasin;

    @Column(name = "id_mouvement")
    private Long mouvementId;
}
