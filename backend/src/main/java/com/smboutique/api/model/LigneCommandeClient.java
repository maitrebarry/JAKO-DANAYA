package com.smboutique.api.model;

import jakarta.persistence.*;
import lombok.Data;
import lombok.ToString;

@Entity
@Data
@ToString(exclude = {"commandeClient"})
@Table(name = "ligne_commande_client", indexes = {
        @Index(name = "idx_ligne_commande_client_id_produit", columnList = "id_produit"),
        @Index(name = "idx_ligne_commande_client_id_cmd_client", columnList = "id_cmd_client")
})
public class LigneCommandeClient {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id_ligne_cl")
    private Long id;

    @ManyToOne
    @JoinColumn(name = "id_produit")
    private Produit produit;

    @ManyToOne
    @JoinColumn(name = "id_cmd_client")
    @com.fasterxml.jackson.annotation.JsonIgnore
    private CommandeClient commandeClient;

    private Integer quantite;

    @Column(name = "quantite_conditionnement")
    private Integer quantiteConditionnement;
    
    @Column(name = "qte_livre")
    private Integer quantiteLivre;

    @Column(name = "new_price_cmndClient")
    private Integer newPrice;

    // Prix "revendeur" saisi pour le reçu (option boutique). N'affecte PAS le prix réel (newPrice),
    // ni la caisse, ni le stock, ni les rapports : sert uniquement à l'affichage sur le reçu + trace.
    @Column(name = "prix_revendeur")
    private Integer prixRevendeur;

    // Which specific emballage (carton, sac...) was ordered, when the product has 2+ and the
    // caller disambiguated. Null for unit orders, single/zero-emballage products, and lines
    // predating this feature.
    @ManyToOne
    @JoinColumn(name = "id_emballage")
    private ProduitEmballage emballage;

    @Enumerated(EnumType.STRING)
    @Column(name = "price_mode")
    private com.smboutique.api.model.PriceMode priceMode;
}
