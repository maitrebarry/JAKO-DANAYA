package com.smboutique.api.model;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.*;
import lombok.Data;
import lombok.ToString;

import java.math.BigDecimal;

@Entity
@Data
@ToString(exclude = {"produit"})
@Table(name = "stock", indexes = {
        @Index(name = "idx_stock_id_produit", columnList = "id_produit"),
        @Index(name = "idx_stock_id_magasin", columnList = "id_magasin"),
        @Index(name = "idx_stock_id_boutique", columnList = "id_boutique")
})
public class Stock {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id_stock")
    private Long id;

    @Column(name = "quantite_disponible")
    private Integer quantiteDisponible;

    @Column(name = "cost_average")
    private BigDecimal costAverage;

    @Column(name = "last_purchase_price")
    private BigDecimal lastPurchasePrice;

    @ManyToOne
    @JoinColumn(name = "id_produit")
    @JsonIgnore
    private Produit produit;

    @ManyToOne
    @JoinColumn(name = "id_magasin")
    @JsonIgnore
    private Magasin magasin;

    @ManyToOne
    @JoinColumn(name = "id_boutique")
    @JsonIgnore
    private Boutique boutique;
}