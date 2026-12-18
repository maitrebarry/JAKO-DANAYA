package com.smboutique.api.service;

import com.smboutique.api.model.*;
import com.smboutique.api.repository.*;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

/** Supprime une vente en remettant les produits en stock et en retirant son montant de la caisse. */
@Service
public class VenteSuppressionService {

    private final VenteRepository venteRepository;
    private final LigneVenteRepository ligneVenteRepository;
    private final MouvementRepository mouvementRepository;
    private final StockRepository stockRepository;
    private final CaisseRepository caisseRepository;
    private final CaisseTransactionService caisseTransactionService;
    private final CaisseMovementService caisseMovementService;
    private final InventaireService inventaireService;
    private final MouvementService mouvementService;

    public VenteSuppressionService(VenteRepository venteRepository, LigneVenteRepository ligneVenteRepository,
                                   MouvementRepository mouvementRepository, StockRepository stockRepository,
                                   CaisseRepository caisseRepository, CaisseTransactionService caisseTransactionService,
                                   CaisseMovementService caisseMovementService, InventaireService inventaireService,
                                   MouvementService mouvementService) {
        this.venteRepository = venteRepository;
        this.ligneVenteRepository = ligneVenteRepository;
        this.mouvementRepository = mouvementRepository;
        this.stockRepository = stockRepository;
        this.caisseRepository = caisseRepository;
        this.caisseTransactionService = caisseTransactionService;
        this.caisseMovementService = caisseMovementService;
        this.inventaireService = inventaireService;
        this.mouvementService = mouvementService;
    }

    @Transactional
    public void supprimer(Long venteId, Utilisateur user) {
        Vente vente = venteRepository.findByIdForUpdate(venteId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Vente introuvable"));
        Long boutiqueId = vente.getBoutique() != null ? vente.getBoutique().getId() : null;
        if (boutiqueId != null && inventaireService.existsActiveInventoryForBoutique(boutiqueId)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Opération bloquée : inventaire actif pour cette boutique");
        }

        List<LigneVente> lignes = ligneVenteRepository.findByVenteId(venteId);
        for (LigneVente ligne : lignes) {
            remettreEnStock(ligne, boutiqueId);
        }
        debiterCaisse(vente, boutiqueId, user);

        ligneVenteRepository.deleteAll(lignes);
        venteRepository.delete(vente);
        venteRepository.flush();
        mouvementService.log("VENTE", "SUPPRESSION", "Vente supprimée", venteId, boutiqueId, null,
                user != null ? user.getId() : null, vente.montantEncaisse().doubleValue());
    }

    private void remettreEnStock(LigneVente ligne, Long boutiqueId) {
        List<Mouvement> sorties = mouvementRepository.findByLigneVenteId(ligne.getId());
        for (Mouvement sortie : sorties) {
            if ("SORTIE".equalsIgnoreCase(sortie.getTypeMouvement()) && sortie.getQuantite() != null) {
                Stock stock = sortie.getStock();
                if (stock == null && ligne.getProduit() != null && boutiqueId != null) {
                    stock = stockRepository.findFirstByProduitIdAndBoutiqueIdAndMagasinIsNull(ligne.getProduit().getId(), boutiqueId).orElse(null);
                }
                if (stock == null) {
                    throw new ResponseStatusException(HttpStatus.CONFLICT, "Stock introuvable : la vente ne peut pas être supprimée");
                }
                stock = stockRepository.findByIdForUpdate(stock.getId()).orElseThrow();
                int actuel = stock.getQuantiteDisponible() == null ? 0 : stock.getQuantiteDisponible();
                stock.setQuantiteDisponible(actuel + sortie.getQuantite());
                stockRepository.save(stock);
            }
        }
        mouvementRepository.deleteAll(sorties);
    }

    private void debiterCaisse(Vente vente, Long boutiqueId, Utilisateur user) {
        int montant = vente.montantEncaisse().intValue();
        String reference = vente.getReferenceCaisse();
        if (montant <= 0 || reference == null || reference.isBlank() || boutiqueId == null) return;

        Caisse caisse = caisseRepository.findFirstByReferenceAndBoutiqueIdOrderByIdDesc(reference, boutiqueId)
                .flatMap(c -> caisseRepository.findByIdForUpdate(c.getId()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT, "Caisse de la vente introuvable : la vente ne peut pas être supprimée"));
        int avant = caisse.getMontantTotal() == null ? 0 : caisse.getMontantTotal();
        if (avant < montant) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Solde de caisse insuffisant pour annuler cette vente");
        }
        caisse.setMontantTotal(avant - montant);
        caisseRepository.save(caisse);

        Long userId = user != null ? user.getId() : null;
        CaisseTransaction tx = new CaisseTransaction();
        tx.setType(CaisseTransaction.TransactionType.REVERSAL);
        tx.setMontant(montant);
        tx.setReferenceCaisse(reference);
        tx.setUserId(userId);
        tx.setBoutiqueId(boutiqueId);
        tx.setRaison("Vente supprimée");
        caisseTransactionService.save(tx);

        CaisseMovement mv = new CaisseMovement();
        mv.setType(CaisseMovement.MovementType.REVERSAL);
        mv.setMontant(montant);
        mv.setBalanceBefore(avant);
        mv.setBalanceAfter(caisse.getMontantTotal());
        mv.setReferenceCaisse(reference);
        mv.setBoutiqueId(boutiqueId);
        mv.setUserId(userId);
        mv.setRaison("Vente supprimée");
        caisseMovementService.save(mv);
    }
}
