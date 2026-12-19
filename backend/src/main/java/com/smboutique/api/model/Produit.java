package com.smboutique.api.model;

import jakarta.persistence.*;
import lombok.Data;
import lombok.ToString;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

@Entity
@Data
@ToString(exclude = {"stocks", "emballages"})
@Table(name = "tbl_product")
@EntityListeners(AuditingEntityListener.class)
public class Produit {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id_produit")
    private Long id;

    @Column(name = "nom_produit")
    private String nomProduit;

    @ManyToOne
    @JoinColumn(name = "id_unite")
    private Unite unite;

    @Column(name = "unite_conditionnement")
    private String uniteConditionnement;

    @Column(name = "nombre_unites_par_conditionnement")
    private Integer nombreUnitesParConditionnement;

    @Column(name = "product_image")
    private String productImage;

    @Column(name = "caracteristique", columnDefinition = "TEXT")
    private String caracteristique;

    // Code lu par le scanner (EAN, UPC...) ; unique dans une boutique.
    @Column(name = "code_barres", length = 64)
    private String codeBarres;

    @Column(name = "prix_detail")
    private Integer prixDetail;

    @Column(name = "prix_en_gros")
    private Integer prixEnGros;

    @Column(name = "prix_achat")
    private Integer prixAchat;

    @Column(name = "marge_gros")
    private BigDecimal margeGros;

    @Column(name = "marge_detail")
    private BigDecimal margeDetail;

    @Column(name = "alerte_stock")
    private Integer alerteStock;

    @CreatedDate
    @Column(name = "date_creation", updatable = false)
    private LocalDateTime dateCreation;

    @OneToMany(mappedBy = "produit", cascade = CascadeType.ALL, fetch = FetchType.LAZY)
    private List<Stock> stocks;

    // Ways this product can be sold as a pack (e.g. Carton x24, Sac x6). At most one is
    // flagged estParDefaut=true, which is mirrored into unite/nombreUnitesParConditionnement
    // above so every flow that hasn't been migrated to the emballage list keeps working unchanged.
    @OneToMany(mappedBy = "produit", cascade = CascadeType.ALL, fetch = FetchType.LAZY)
    private List<ProduitEmballage> emballages;

    @Transient
    private List<Long> magasinIds;

    @Transient
    private Integer quantiteInitialeConditionnements;

    @Transient
    private List<Map<String, Object>> magasinStocks;

    // Coût moyen pondéré du stock actuellement disponible (moyenne des costAverage de chaque
    // stock, pondérée par leur quantité) — à utiliser pour toute estimation financière (valeur
    // du stock, bénéfice) à la place de prixAchat, qui en mode de marge MANUEL reflète le
    // dernier prix fournisseur payé plutôt qu'une moyenne.
    @Transient
    private java.math.BigDecimal coutMoyenStock;
}
