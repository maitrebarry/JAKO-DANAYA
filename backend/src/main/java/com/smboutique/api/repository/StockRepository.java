package com.smboutique.api.repository;

import com.smboutique.api.model.Stock;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import jakarta.persistence.LockModeType;

import java.util.List;
import java.util.Optional;

@Repository
public interface StockRepository extends JpaRepository<Stock, Long> {

    List<Stock> findByProduitId(Long produitId);

    List<Stock> findByMagasinId(Long magasinId);

    Optional<Stock> findByProduitIdAndMagasinId(Long produitId, Long magasinId);

    // Pessimistic lock helper to avoid lost updates on quantiteDisponible/CMP
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT s FROM Stock s WHERE s.id = :id")
    Optional<Stock> findByIdForUpdate(@Param("id") Long id);

    @Query("SELECT s FROM Stock s LEFT JOIN FETCH s.produit LEFT JOIN FETCH s.magasin WHERE (:produitId IS NULL OR s.produit.id = :produitId) AND (s.boutique.id = :boutiqueId OR (s.magasin IS NOT NULL AND s.magasin.boutique.id = :boutiqueId))")
    List<Stock> findByProduitIdAndBoutiqueId(@Param("produitId") Long produitId, @Param("boutiqueId") Long boutiqueId);

    // ----- New: explicit scope-aware lookups (critical: rely on id_magasin presence) -----
    @Query("SELECT s FROM Stock s LEFT JOIN FETCH s.produit LEFT JOIN FETCH s.magasin WHERE s.produit.id = :produitId AND s.boutique.id = :boutiqueId AND s.magasin IS NULL")
    java.util.List<Stock> findByProduitIdAndBoutiqueIdAndMagasinIsNull(@Param("produitId") Long produitId, @Param("boutiqueId") Long boutiqueId);

    @Query("SELECT s FROM Stock s LEFT JOIN FETCH s.produit LEFT JOIN FETCH s.magasin WHERE s.produit.id = :produitId AND s.magasin IS NOT NULL AND (s.boutique.id = :boutiqueId OR s.magasin.boutique.id = :boutiqueId)")
    java.util.List<Stock> findByProduitIdAndBoutiqueIdAndMagasinIsNotNull(@Param("produitId") Long produitId, @Param("boutiqueId") Long boutiqueId);

    // convenience: return single stock matching scope (prefer first match)
    default java.util.Optional<Stock> findFirstByProduitIdAndBoutiqueIdAndMagasinIsNull(Long produitId, Long boutiqueId) {
        java.util.List<Stock> l = findByProduitIdAndBoutiqueIdAndMagasinIsNull(produitId, boutiqueId);
        return l == null || l.isEmpty() ? java.util.Optional.empty() : java.util.Optional.of(l.get(0));
    }

    default java.util.Optional<Stock> findFirstByProduitIdAndBoutiqueIdAndMagasinIsNotNull(Long produitId, Long boutiqueId) {
        java.util.List<Stock> l = findByProduitIdAndBoutiqueIdAndMagasinIsNotNull(produitId, boutiqueId);
        return l == null || l.isEmpty() ? java.util.Optional.empty() : java.util.Optional.of(l.get(0));
    }

    // Return all boutique-level stocks for a boutique (magasin IS NULL)
    @Query("SELECT s FROM Stock s LEFT JOIN FETCH s.produit LEFT JOIN FETCH s.magasin WHERE s.boutique.id = :boutiqueId AND s.magasin IS NULL")
    java.util.List<Stock> findByBoutiqueIdAndMagasinIsNull(@Param("boutiqueId") Long boutiqueId);

    // Totaux calculés par la base : charger tous les stocks de toutes les boutiques pour les additionner
    // en Java épuisait la mémoire du serveur.
    String PERIMETRE = "(:boutiqueId IS NULL OR s.boutique.id = :boutiqueId) AND (:magasinId IS NULL OR s.magasin.id = :magasinId)";
    String STOCK_BAS = " AND s.produit.alerteStock IS NOT NULL AND (s.quantiteDisponible IS NULL OR s.quantiteDisponible <= s.produit.alerteStock)";

    @Query("SELECT COUNT(s) FROM Stock s WHERE " + PERIMETRE + STOCK_BAS)
    long compterStocksBas(@Param("boutiqueId") Long boutiqueId, @Param("magasinId") Long magasinId);

    @Query("SELECT s FROM Stock s JOIN FETCH s.produit LEFT JOIN FETCH s.magasin WHERE " + PERIMETRE + STOCK_BAS)
    List<Stock> trouverStocksBas(@Param("boutiqueId") Long boutiqueId, @Param("magasinId") Long magasinId);

    @Query("SELECT SUM(s.costAverage * s.quantiteDisponible) FROM Stock s WHERE " + PERIMETRE)
    java.math.BigDecimal sommerValeur(@Param("boutiqueId") Long boutiqueId, @Param("magasinId") Long magasinId);

    @Query("SELECT DISTINCT s.produit.id FROM Stock s WHERE s.magasin.id = :magasinId")
    java.util.Set<Long> trouverIdsProduitsDuMagasin(@Param("magasinId") Long magasinId);
}
