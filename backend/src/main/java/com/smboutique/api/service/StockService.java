package com.smboutique.api.service;

import com.smboutique.api.model.Stock;

import java.util.List;
import java.util.Optional;

public interface StockService {

    List<Stock> getAllStocks();

    Optional<Stock> getStockById(Long id);

    Stock saveStock(Stock stock);

    void deleteStock(Long id);

    List<Stock> getStocksByProduit(Long produitId);

    List<Stock> getStocksByMagasin(Long magasinId);

    Optional<Stock> getStockByProduitAndMagasin(Long produitId, Long magasinId);

    List<Stock> getStocksByProduitAndBoutique(Long produitId, Long boutiqueId);

    /**
     * Retourne uniquement les stocks de niveau boutique (magasin IS NULL) pour une boutique donnée.
     */
    List<Stock> getBoutiqueLevelStocks(Long boutiqueId);

    /** Nombre de stocks au niveau du seuil d'alerte ou en dessous (null = sans filtre). */
    long compterStocksBas(Long boutiqueId, Long magasinId);

    List<Stock> trouverStocksBas(Long boutiqueId, Long magasinId);

    /** Valeur du stock au coût moyen pondéré. */
    java.math.BigDecimal valeurStock(Long boutiqueId, Long magasinId);

    java.util.Set<Long> idsProduitsDuMagasin(Long magasinId);
}
