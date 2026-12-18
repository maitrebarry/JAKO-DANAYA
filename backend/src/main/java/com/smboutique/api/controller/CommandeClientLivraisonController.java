package com.smboutique.api.controller;

import com.smboutique.api.model.*;
import com.smboutique.api.repository.StockRepository;
import com.smboutique.api.service.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

@RestController
@CrossOrigin(origins = "*")
public class CommandeClientLivraisonController {

    @Autowired
    private com.smboutique.api.repository.CommandeClientRepository commandeClientRepository;

    @Autowired
    private com.smboutique.api.service.CommandeClientService commandeClientService;

    @Autowired
    private com.smboutique.api.service.LigneCommandeClientService ligneCommandeClientService;

    @Autowired
    private StockService stockService;

    @Autowired
    private StockRepository stockRepository;

    @Autowired
    private LivraisonService livraisonService;

    @Autowired
    private LigneLivraisonService ligneLivraisonService;

    @Autowired
    private MouvementService mouvementService;

    @Autowired
    private UtilisateurService utilisateurService;

    private com.smboutique.api.model.Utilisateur getCurrentUser() {
        org.springframework.security.core.Authentication authentication = org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || authentication.getName() == null) {
            throw new RuntimeException("Utilisateur authentifié introuvable");
        }
        return utilisateurService.findByEmail(authentication.getName())
                .orElseThrow(() -> new RuntimeException("Utilisateur authentifié introuvable"));
    }

    private boolean isSuperAdmin(Utilisateur user) {
        if (user == null) return false;
        // Determine superadmin by role membership only
        return user.getRoles() != null && user.getRoles().stream().anyMatch(r -> "SUPERADMIN".equalsIgnoreCase(r.getName()));
    }

    private boolean hasPermission(Utilisateur user, String permissionName) {
        if (user == null) return false;
        return (user.getPermissions() != null && user.getPermissions().stream().anyMatch(p -> p.getName().equals(permissionName))) || utilisateurService.hasPermission(user, permissionName);
    }

    public static class LivraisonLineRequest {
        public Long ligneCommandeId;
        public Long stockId;
        public Integer quantite;
        // optional: quantity expressed in conditionnement (e.g., cartons)
        public Integer quantiteConditionnement;
    }

    public static class CommandeClientLivraisonRequest {
        public String reference;
        public List<LivraisonLineRequest> lignes = new ArrayList<>();
    }

    @PostMapping("/api/commandes-clients/{commandeId}/livraisons")
    @Transactional
    public ResponseEntity<?> deliverCommandeClient(@PathVariable Long commandeId, @RequestBody CommandeClientLivraisonRequest request) {
        Utilisateur user = getCurrentUser();
        if (!hasPermission(user, "LIVRAISON_ECRITURE") && !isSuperAdmin(user)) {
            return ResponseEntity.status(403).build();
        }

        // Verrou sur la commande : deux livraisons simultanées ne doivent pas dépasser la quantité commandée.
        Optional<CommandeClient> ccOpt = commandeClientRepository.findByIdForUpdate(commandeId);
        if (!ccOpt.isPresent()) return ResponseEntity.notFound().build();
        CommandeClient cc = ccOpt.get();
        Long boutiqueId = cc.getBoutique() != null ? cc.getBoutique().getId() : com.smboutique.api.security.BoutiqueAccess.boutiqueIdOf(user);

        try {
            // Validate
            for (LivraisonLineRequest lr : request.lignes) {
                // skip lines without any quantity
                if ((lr.quantite == null || lr.quantite <= 0) && (lr.quantiteConditionnement == null || lr.quantiteConditionnement <= 0)) continue;
                LigneCommandeClient lcc = ligneCommandeClientService.findById(lr.ligneCommandeId).orElseThrow(() -> new RuntimeException("LigneCommandeClient introuvable"));
                if (lcc.getCommandeClient() == null || !lcc.getCommandeClient().getId().equals(commandeId)) throw new RuntimeException("LigneCommandeClient ne correspond pas à la commande");
                boolean orderedInConditionnement = lcc.getQuantiteConditionnement() != null && lcc.getQuantiteConditionnement() > 0;
                Stock stock = stockService.getStockById(lr.stockId).orElseThrow(() -> new RuntimeException("Stock introuvable"));
                // Business rule: delivery must use boutique-level stock
                if (stock.getMagasin() != null) throw new RuntimeException("Livraison depuis un stock magasin interdite. Utilisez le stock boutique.");
                if (com.smboutique.api.security.BoutiqueAccess.isForeign(stock, boutiqueId)) throw new RuntimeException("Ce stock n'appartient pas à la boutique de la commande");
                if (stock.getProduit() != null && lcc.getProduit() != null && !stock.getProduit().getId().equals(lcc.getProduit().getId())) {
                    throw new RuntimeException("Le stock choisi ne correspond pas au produit commandé");
                }
                Integer available = stock.getQuantiteDisponible() != null ? stock.getQuantiteDisponible() : 0;
                // compute requested quantity in units for validation
                int requestedUnits = 0;
                if (lr.quantite != null && lr.quantite > 0) requestedUnits = lr.quantite;
                else if (lr.quantiteConditionnement != null && lr.quantiteConditionnement > 0) {
                    if (!orderedInConditionnement) {
                        throw new RuntimeException("La ligne '" + (lcc.getProduit() != null ? lcc.getProduit().getNomProduit() : "") + "' a été commandée en unité (U). Veuillez livrer en U.");
                    }
                    int mul = lcc.getEmballage() != null ? lcc.getEmballage().getNombreUnites()
                            : (lcc.getProduit() != null && lcc.getProduit().getNombreUnitesParConditionnement() != null ? lcc.getProduit().getNombreUnitesParConditionnement() : 1);
                    requestedUnits = lr.quantiteConditionnement * mul;
                }
                if (available < requestedUnits) throw new RuntimeException("Stock insuffisant pour le produit " + (lcc.getProduit() != null ? lcc.getProduit().getId() : ""));
            }

            // Create Livraison
            Livraison liv = new Livraison();
            liv.setDateLivraison(LocalDateTime.now());
            liv.setReference(request.reference != null ? request.reference : "LC-" + System.currentTimeMillis());
            liv.setCommandeClient(cc);
            Livraison savedLiv = livraisonService.save(liv);

            for (LivraisonLineRequest lr : request.lignes) {
                if ((lr.quantite == null || lr.quantite <= 0) && (lr.quantiteConditionnement == null || lr.quantiteConditionnement <= 0)) continue;
                LigneCommandeClient lcc = ligneCommandeClientService.findById(lr.ligneCommandeId).orElseThrow(() -> new RuntimeException("LigneCommandeClient introuvable"));
                boolean orderedInConditionnement = lcc.getQuantiteConditionnement() != null && lcc.getQuantiteConditionnement() > 0;
                Stock stock = stockService.getStockById(lr.stockId).orElseThrow(() -> new RuntimeException("Stock introuvable"));

                // compute quantity in units
                int qtyUnits = 0;
                if (lr.quantite != null && lr.quantite > 0) qtyUnits = lr.quantite;
                else if (lr.quantiteConditionnement != null && lr.quantiteConditionnement > 0) {
                    if (!orderedInConditionnement) {
                        throw new RuntimeException("La ligne '" + (lcc.getProduit() != null ? lcc.getProduit().getNomProduit() : "") + "' a été commandée en unité (U). Veuillez livrer en U.");
                    }
                    int mul = lcc.getEmballage() != null ? lcc.getEmballage().getNombreUnites()
                            : (lcc.getProduit() != null && lcc.getProduit().getNombreUnitesParConditionnement() != null ? lcc.getProduit().getNombreUnitesParConditionnement() : 1);
                    qtyUnits = lr.quantiteConditionnement * mul;
                }

                // decrement stock (under lock to avoid lost updates)
                if (stock.getId() != null) {
                    stock = stockRepository.findByIdForUpdate(stock.getId()).orElse(stock);
                }
                Integer available = stock.getQuantiteDisponible() != null ? stock.getQuantiteDisponible() : 0;
                if (available < qtyUnits) throw new RuntimeException("Stock insuffisant");
                stock.setQuantiteDisponible(available - qtyUnits);
                stockService.saveStock(stock);

                // create ligne livraison
                com.smboutique.api.model.LigneLivraison ligneLivraison = new com.smboutique.api.model.LigneLivraison();
                ligneLivraison.setLivraison(savedLiv);
                ligneLivraison.setQuantiteRecu(qtyUnits);
                ligneLivraison.setProduit(lcc.getProduit());
                ligneLivraison.setEmballage(lcc.getEmballage());
                ligneLivraisonService.save(ligneLivraison);

                // update qte_livre on ligne commande client
                Integer qteLivreActuelle = lcc.getQuantiteLivre() != null ? lcc.getQuantiteLivre() : 0;
                if (lcc.getQuantite() != null && qteLivreActuelle + qtyUnits > lcc.getQuantite()) {
                    throw new RuntimeException("Quantité livrée supérieure à la quantité restante pour " + (lcc.getProduit() != null ? lcc.getProduit().getNomProduit() : "ce produit"));
                }
                lcc.setQuantiteLivre(qteLivreActuelle + qtyUnits);
                ligneCommandeClientService.save(lcc);

                // create mouvement (SORTIE)
                Mouvement mv = new Mouvement();
                mv.setProduit(lcc.getProduit());
                mv.setQuantite(qtyUnits);
                mv.setDateMouvement(LocalDateTime.now());
                mv.setStock(stock);
                mv.setTypeMouvement("SORTIE");
                mv.setBoutique(cc.getBoutique() != null ? cc.getBoutique() : user.getBoutique());
                mv.setLigneLivraison(ligneLivraison);
                mouvementService.save(mv);
            }

            return ResponseEntity.ok(savedLiv);
        } catch (Exception e) {
            org.springframework.transaction.interceptor.TransactionAspectSupport.currentTransactionStatus().setRollbackOnly();
            return ResponseEntity.status(500).body(e.getMessage());
        }
    }
}
