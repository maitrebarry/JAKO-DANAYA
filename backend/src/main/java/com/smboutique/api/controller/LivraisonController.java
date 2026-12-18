package com.smboutique.api.controller;

import com.smboutique.api.model.Livraison;
import com.smboutique.api.repository.StockRepository;
import com.smboutique.api.service.LivraisonService;
import com.smboutique.api.service.LigneLivraisonService;
import com.smboutique.api.service.LigneCommandeClientService;
import com.smboutique.api.service.StockService;import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import java.util.List;

@RestController
@RequestMapping("/api/livraisons")
@CrossOrigin(origins = "*")
public class LivraisonController {

    @Autowired
    private LivraisonService livraisonService;

    @Autowired
    private LigneLivraisonService ligneLivraisonService;

    @Autowired
    private LigneCommandeClientService ligneCommandeClientService;

    @Autowired
    private StockService stockService;

    @Autowired
    private StockRepository stockRepository;

    @Autowired
    private com.smboutique.api.repository.LivraisonRepository livraisonRepository;

    @Autowired
    private com.smboutique.api.repository.CommandeClientRepository commandeClientRepository;

    @Autowired
    private com.smboutique.api.service.UtilisateurService utilisateurService;

    @Autowired
    private com.smboutique.api.service.PdfService pdfService;

    @Autowired
    private com.smboutique.api.service.MouvementService mouvementService;

    private com.smboutique.api.model.Utilisateur getCurrentUser() {
        org.springframework.security.core.Authentication authentication = org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || authentication.getName() == null) {
            throw new RuntimeException("Utilisateur authentifié introuvable");
        }
        return utilisateurService.findByEmail(authentication.getName()).orElseThrow(() -> new RuntimeException("Utilisateur authentifié introuvable"));
    }

    private boolean isSuperAdmin(com.smboutique.api.model.Utilisateur user) {
        if (user == null) return false;
        return user.getRoles() != null && user.getRoles().stream().anyMatch(r -> "SUPERADMIN".equalsIgnoreCase(r.getName()));
    }
    @GetMapping
    public List<Livraison> getAllLivraisons() {
        com.smboutique.api.model.Utilisateur current = getCurrentUser();
        if (isSuperAdmin(current)) return livraisonService.findAll();
        return livraisonService.findByBoutiqueId(com.smboutique.api.security.BoutiqueAccess.scope(current, null));
    }

    @GetMapping("/{id}")
    public ResponseEntity<Livraison> getLivraisonById(@PathVariable Long id) {
        return livraisonService.findById(id)
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.notFound().build());
    }

    @GetMapping("/{id}/pdf")
    public void getLivraisonPdf(@PathVariable Long id, jakarta.servlet.http.HttpServletResponse response) {
        try {
            pdfService.writeLivraisonPdf(id, response);
            try {
                Long userId = null;
                try {
                    var auth = org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication();
                    if (auth != null && auth.getName() != null) {
                        var u = utilisateurService.findByEmail(auth.getName()).orElse(null);
                        if (u != null) userId = u.getId();
                    }
                } catch (Exception ignore) {}
                var lopt = livraisonService.findById(id);
                if (lopt.isPresent()) {
                    var l = lopt.get();
                    Long boutiqueId = l.getCommandeClient() != null && l.getCommandeClient().getBoutique() != null ? l.getCommandeClient().getBoutique().getId() : null;
                    mouvementService.log("DOCUMENT", "LIVRAISON_PDF", "Génération PDF - LIVRAISON", id, boutiqueId, null, userId, null);
                }
            } catch (Exception ignore) {}
        } catch (Exception e) {
            try { response.sendError(500); } catch (Exception ignored) {}
        }
    }

    @PostMapping("/{id}/cancel")
    @Transactional
    public ResponseEntity<Object> cancelLivraison(@PathVariable Long id, @RequestBody(required = false) java.util.Map<String, String> body) {
        org.springframework.security.core.Authentication authentication = org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || authentication.getName() == null) {
            return ResponseEntity.status(403).build();
        }
        com.smboutique.api.model.Utilisateur user = utilisateurService.findByEmail(authentication.getName()).orElse(null);
        if (user == null) return ResponseEntity.status(403).build();
        boolean hasPerm = isSuperAdmin(user) || utilisateurService.hasPermission(user, "RECEPTION_SUPPRESSION") || utilisateurService.hasPermission(user, "RECEPTION_ANNULATION");
        if (!hasPerm) return ResponseEntity.status(403).build();

        // Verrou : deux annulations simultanées ne doivent pas remettre deux fois la marchandise en stock.
        java.util.Optional<Livraison> opt = livraisonRepository.findByIdForUpdate(id);
        if (opt.isEmpty()) return ResponseEntity.notFound().build();
        Livraison livraison = opt.get();
        if (livraison.getAnnule() != null && livraison.getAnnule()) {
            return ResponseEntity.badRequest().body(java.util.Map.of("error", "Livraison déjà annulée"));
        }
        try {
            // revert stocks and ligne commande quantiteLivre
            java.util.List<com.smboutique.api.model.LigneLivraison> lignes = ligneLivraisonService.findByLivraisonId(livraison.getId());
            // Chargées une seule fois avant la boucle : rechargeaient auparavant TOUT le stock et
            // TOUTES les lignes de commande client du système, à CHAQUE ligne de livraison annulée.
            Long boutiqueId = livraison.getCommandeClient() != null && livraison.getCommandeClient().getBoutique() != null
                    ? livraison.getCommandeClient().getBoutique().getId() : null;
            if (boutiqueId == null) {
                return ResponseEntity.status(409).body(java.util.Map.of("error", "Annulation impossible : la boutique de cette livraison est inconnue"));
            }
            java.util.List<com.smboutique.api.model.LigneCommandeClient> commandeClientLignes =
                    livraison.getCommandeClient() != null
                            ? ligneCommandeClientService.findByCommandeClientId(livraison.getCommandeClient().getId())
                            : java.util.Collections.emptyList();
            for (com.smboutique.api.model.LigneLivraison ll : lignes) {
                // revert stock (add back)
                if (ll.getProduit() != null && ll.getProduit().getId() != null && ll.getQuantiteRecu() != null && ll.getQuantiteRecu() > 0) {
                    // Les livraisons sortent toujours du stock boutique, jamais d'un magasin : y remettre la marchandise.
                    java.util.Optional<com.smboutique.api.model.Stock> sOpt = stockRepository.findFirstByProduitIdAndBoutiqueIdAndMagasinIsNull(ll.getProduit().getId(), boutiqueId);
                    if (sOpt.isEmpty()) {
                        com.smboutique.api.util.TxUtils.annulerTransaction();
                        return ResponseEntity.status(409).body(java.util.Map.of("error", "Annulation impossible : stock boutique introuvable pour " + ll.getProduit().getNomProduit()));
                    }
                    {
                        com.smboutique.api.model.Stock s = sOpt.get();
                        if (s.getId() != null) {
                            s = stockRepository.findByIdForUpdate(s.getId()).orElse(s);
                        }
                        Integer cur = s.getQuantiteDisponible() != null ? s.getQuantiteDisponible() : 0;
                        s.setQuantiteDisponible(cur + ll.getQuantiteRecu());
                        stockService.saveStock(s);
                    }
                }
                // reduce quantiteLivre on related commande ligne
                // La quantité annulée est répartie : un même produit peut figurer sur plusieurs lignes de la commande.
                int reste = ll.getQuantiteRecu() != null ? ll.getQuantiteRecu() : 0;
                for (com.smboutique.api.model.LigneCommandeClient lcc : commandeClientLignes) {
                    if (reste <= 0 || ll.getProduit() == null) break;
                    if (lcc.getProduit() == null || lcc.getProduit().getId() == null || !lcc.getProduit().getId().equals(ll.getProduit().getId())) continue;
                    int livre = lcc.getQuantiteLivre() != null ? lcc.getQuantiteLivre() : 0;
                    int retire = Math.min(livre, reste);
                    if (retire <= 0) continue;
                    lcc.setQuantiteLivre(livre - retire);
                    ligneCommandeClientService.save(lcc);
                    reste -= retire;
                }
            }

            livraison.setAnnule(true);
            livraison.setAnnuleAt(java.time.LocalDateTime.now());
            livraison.setAnnulePar(user.getId());
            livraison.setAnnuleReason(body != null ? body.getOrDefault("reason", null) : null);
            livraisonService.save(livraison);
            return ResponseEntity.ok(java.util.Map.of("id", livraison.getId(), "annule", true));
        } catch (Exception ex) {
            com.smboutique.api.util.TxUtils.annulerTransaction();
            return ResponseEntity.status(500).body(java.util.Map.of("error", "Internal server error"));
        }
    }

    @PostMapping
    public Livraison createLivraison(@RequestBody Livraison livraison) {
        exigerLivraisonEcriture();
        livraison.setCommandeClient(commandeAccessible(livraison.getCommandeClient()));
        return livraisonService.save(livraison);
    }
    private void exigerLivraisonEcriture() {
        com.smboutique.api.model.Utilisateur user = getCurrentUser();
        if (!isSuperAdmin(user) && !utilisateurService.hasPermission(user, "LIVRAISON_ECRITURE")) {
            throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.FORBIDDEN, "Permission requise : LIVRAISON_ECRITURE");
        }
    }

    private com.smboutique.api.model.CommandeClient commandeAccessible(com.smboutique.api.model.CommandeClient demandee) {
        if (demandee == null || demandee.getId() == null) {
            throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.BAD_REQUEST, "Commande requise");
        }
        com.smboutique.api.model.CommandeClient commande = commandeClientRepository.findById(demandee.getId())
                .orElseThrow(() -> new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.NOT_FOUND, "Commande introuvable"));
        if (!com.smboutique.api.security.BoutiqueAccess.canAccess(getCurrentUser(), commande.getBoutique())) {
            throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.FORBIDDEN, "Commande d'une autre boutique");
        }
        return commande;
    }

    @PutMapping("/{id}")
    public ResponseEntity<Livraison> updateLivraison(@PathVariable Long id, @RequestBody Livraison livraisonDetails) {
        exigerLivraisonEcriture();
        return livraisonService.findById(id)
                .map(livraison -> {
                    livraison.setReference(livraisonDetails.getReference());
                    livraison.setDateLivraison(livraisonDetails.getDateLivraison());
                    // La commande livrée ne change pas : le stock et les quantités livrées en dépendent.
                    return ResponseEntity.ok(livraisonService.save(livraison));
                })
                .orElse(ResponseEntity.notFound().build());
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deleteLivraison(@PathVariable Long id) {
        exigerLivraisonEcriture();
        return livraisonService.findById(id)
                .map(livraison -> {
                    if (!Boolean.TRUE.equals(livraison.getAnnule())) {
                        throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.CONFLICT, "Annulez d'abord la livraison : le stock doit être remis à jour");
                    }
                    livraisonService.deleteById(id);
                    return ResponseEntity.ok().<Void>build();
                })
                .orElse(ResponseEntity.notFound().build());
    }

    @GetMapping("/boutique/{boutiqueId}")
    public ResponseEntity<java.util.List<Livraison>> getLivraisonsByBoutique(@PathVariable Long boutiqueId) {
        com.smboutique.api.model.Utilisateur current = getCurrentUser();
        if (!isSuperAdmin(current) && (current.getBoutique() == null || !current.getBoutique().getId().equals(boutiqueId))) {
            return ResponseEntity.status(403).build();
        }
        java.util.List<Livraison> livs = livraisonService.findByBoutiqueId(boutiqueId);
        return ResponseEntity.ok(livs);
    }
}
