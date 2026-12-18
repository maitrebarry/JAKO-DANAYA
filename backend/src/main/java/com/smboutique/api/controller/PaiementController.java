package com.smboutique.api.controller;

import com.smboutique.api.model.Paiement;
import com.smboutique.api.model.CommandeFournisseur;
import com.smboutique.api.service.PaiementService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import java.util.List;

@RestController
@RequestMapping("/api/paiements")
@CrossOrigin(origins = "*")
public class PaiementController {

    @Autowired
    private PaiementService paiementService;

    @Autowired
    private com.smboutique.api.repository.PaiementRepository paiementRepository;

    @Autowired
    private com.smboutique.api.service.PdfService pdfService;

    @Autowired
    private com.smboutique.api.service.MouvementService mouvementService;

    @Autowired
    private com.smboutique.api.service.CommandeFournisseurService commandeFournisseurService;

    @Autowired
    private com.smboutique.api.service.UtilisateurService utilisateurService;

    @Autowired
    private com.smboutique.api.service.CaisseService caisseService;

    @Autowired
    private com.smboutique.api.repository.CaisseRepository caisseRepository;

    @Autowired
    private com.smboutique.api.service.CaisseTransactionService caisseTransactionService;

    @Autowired
    private com.smboutique.api.service.CaisseMovementService caisseMovementService;

    @GetMapping
    public List<Paiement> getAllPaiements() {
        com.smboutique.api.model.Utilisateur user = currentUser();
        if (com.smboutique.api.security.BoutiqueAccess.isSuperAdmin(user)) return paiementService.findAll();
        return paiementRepository.findByBoutiqueId(com.smboutique.api.security.BoutiqueAccess.scope(user, null));
    }

    private com.smboutique.api.model.Utilisateur currentUser() {
        var auth = org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication();
        return auth == null || auth.getName() == null ? null : utilisateurService.findByEmail(auth.getName()).orElse(null);
    }

    private void exigerPermission(String permission) {
        com.smboutique.api.model.Utilisateur user = currentUser();
        if (!com.smboutique.api.security.BoutiqueAccess.isSuperAdmin(user) && !utilisateurService.hasPermission(user, permission)) {
            throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.FORBIDDEN, "Permission requise : " + permission);
        }
    }

    @GetMapping("/{id}")
    public ResponseEntity<Paiement> getPaiementById(@PathVariable Long id) {
        return paiementService.findById(id)
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.notFound().build());
    }

    @GetMapping("/{id}/pdf")
    public void getPaiementPdf(@PathVariable Long id, jakarta.servlet.http.HttpServletResponse response) {
        try {
            pdfService.writePaiementPdf(id, response);
            try {
                Long userId = null;
                try {
                    var auth = org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication();
                    if (auth != null && auth.getName() != null) {
                        var u = utilisateurService.findByEmail(auth.getName()).orElse(null);
                        if (u != null) userId = u.getId();
                    }
                } catch (Exception ignore) {}
                var popt = paiementService.findById(id);
                if (popt.isPresent()) {
                    var p = popt.get();
                    Long boutiqueId = p.getCommandeFournisseur() != null && p.getCommandeFournisseur().getBoutique() != null ? p.getCommandeFournisseur().getBoutique().getId() : null;
                    Double montant = p.getMontantPaye() != null ? Double.valueOf(p.getMontantPaye()) : null;
                    mouvementService.log("DOCUMENT", "PAIEMENT_PDF", "Génération PDF - PAIEMENT", id, boutiqueId, null, userId, montant);
                }
            } catch (Exception ignore) {}
        } catch (Exception e) {
            try { response.sendError(500); } catch (Exception ignored) {}
        }
    }

    @PostMapping
    public Paiement createPaiement(@RequestBody Paiement paiement) {
        // Un paiement créé ici ne mettrait pas à jour le montant payé de la commande.
        throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.CONFLICT, "Enregistrez le paiement depuis la commande : /api/commandes-fournisseurs/{id}/paiement");
    }

    @PutMapping("/{id}")
    public ResponseEntity<Paiement> updatePaiement(@PathVariable Long id, @RequestBody Paiement paiementDetails) {
        exigerPermission("PAIEMENT_MODIFIER");
        return paiementService.findById(id)
                .map(paiement -> {
                    if (paiementDetails.getMontantPaye() != null && !paiementDetails.getMontantPaye().equals(paiement.getMontantPaye())) {
                        throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.CONFLICT, "Le montant ne peut pas être modifié : annulez ce paiement puis enregistrez-en un nouveau");
                    }
                    paiement.setDatePaie(paiementDetails.getDatePaie());
                    paiement.setReference(paiementDetails.getReference());
                    return ResponseEntity.ok(paiementService.save(paiement));
                })
                .orElse(ResponseEntity.notFound().build());
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deletePaiement(@PathVariable Long id) {
        exigerPermission("PAIEMENT_SUPPRESSION");
        return paiementService.findById(id)
                .map(paiement -> {
                    if (!Boolean.TRUE.equals(paiement.getAnnule())) {
                        throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.CONFLICT, "Annulez d'abord le paiement : le montant payé de la commande doit être remis à jour");
                    }
                    paiementService.deleteById(id);
                    return ResponseEntity.ok().<Void>build();
                })
                .orElse(ResponseEntity.notFound().build());
    }

    @PostMapping("/{id}/cancel")
    @Transactional
    public ResponseEntity<Object> cancelPaiement(@PathVariable Long id, @RequestBody(required = false) java.util.Map<String, String> body) {
        // Basic permission check: require a user with 'PAIEMENT_SUPPRESSION' or 'PAIEMENT_ANNULATION'
        org.springframework.security.core.Authentication authentication = org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || authentication.getName() == null) {
            return ResponseEntity.status(403).build();
        }
        com.smboutique.api.model.Utilisateur user = utilisateurService.findByEmail(authentication.getName()).orElse(null);
        if (user == null) return ResponseEntity.status(403).build();
        boolean hasPerm = com.smboutique.api.security.BoutiqueAccess.isSuperAdmin(user) || utilisateurService.hasPermission(user, "PAIEMENT_SUPPRESSION") || utilisateurService.hasPermission(user, "PAIEMENT_ANNULATION");
        if (!hasPerm) return ResponseEntity.status(403).build();

        java.util.Optional<Paiement> opt = paiementRepository.findByIdForUpdate(id);
        if (opt.isEmpty()) return ResponseEntity.notFound().build();
        Paiement paiement = opt.get();
        if (paiement.getAnnule() != null && paiement.getAnnule()) {
            return ResponseEntity.badRequest().body(java.util.Map.of("error", "Paiement déjà annulé"));
        }
        try {
            CommandeFournisseur cmd = paiement.getCommandeFournisseur();
            int montant = paiement.getMontantPaye() != null ? paiement.getMontantPaye() : 0;
            if (cmd != null) {
                int currentPaie = cmd.getPaie() != null ? cmd.getPaie() : 0;
                cmd.setPaie(Math.max(0, currentPaie - montant));
                commandeFournisseurService.save(cmd);
            }

            // If the payment was applied to a caisse, reverse the caisse montant and record a REVERSAL transaction
            try {
                String refC = paiement.getReferenceCaisse();
                if (refC != null && !refC.trim().isEmpty()) {
                    Long caisseBoutiqueId = cmd != null && cmd.getBoutique() != null ? cmd.getBoutique().getId() : null;
                    java.util.Optional<com.smboutique.api.model.Caisse> maybeC = caisseRepository.findFirstByReferenceAndBoutiqueIdOrderByIdDesc(refC, caisseBoutiqueId);
                    java.util.Optional<com.smboutique.api.model.Caisse> locked = maybeC.flatMap(c -> c.getId() != null ? caisseRepository.findByIdForUpdate(c.getId()) : java.util.Optional.empty());
                    if (locked.isPresent()) {
                        com.smboutique.api.model.Caisse caisse = locked.get();
                        Integer cur = caisse.getMontantTotal() != null ? caisse.getMontantTotal() : 0;
                        Integer before = cur;
                        caisse.setMontantTotal(Math.max(0, cur - montant));
                        caisseService.save(caisse);

                        try {
                            com.smboutique.api.model.CaisseTransaction tx = new com.smboutique.api.model.CaisseTransaction();
                            tx.setType(com.smboutique.api.model.CaisseTransaction.TransactionType.REVERSAL);
                            tx.setMontant(montant);
                            tx.setPaiementId(paiement.getId());
                            tx.setCommandeId(cmd != null ? cmd.getId() : null);
                            tx.setUserId(user.getId());
                            tx.setReferenceCaisse(refC);
                            tx.setBoutiqueId(cmd != null && cmd.getBoutique() != null ? cmd.getBoutique().getId() : null);
                            tx.setRaison(body != null ? body.getOrDefault("reason", "Annulation paiement") : "Annulation paiement");
                            caisseTransactionService.save(tx);
                        } catch (Exception ex) {
                            // Log and continue
                            org.slf4j.LoggerFactory.getLogger(PaiementController.class).warn("Failed to record reversal transaction: {}", ex.getMessage());
                        }

                        // record detailed movement
                        try {
                            com.smboutique.api.model.CaisseMovement mv = new com.smboutique.api.model.CaisseMovement();
                            mv.setType(com.smboutique.api.model.CaisseMovement.MovementType.REVERSAL);
                            mv.setMontant(montant);
                            mv.setBalanceBefore(before);
                            mv.setBalanceAfter(caisse.getMontantTotal());
                            mv.setPaiementId(paiement.getId());
                            mv.setCommandeId(cmd != null ? cmd.getId() : null);
                            mv.setUserId(user.getId());
                            mv.setReferenceCaisse(refC);
                            mv.setBoutiqueId(cmd != null && cmd.getBoutique() != null ? cmd.getBoutique().getId() : null);
                            mv.setRaison(body != null ? body.getOrDefault("reason", "Annulation paiement") : "Annulation paiement");
                            caisseMovementService.save(mv);
                        } catch (Exception mvex) {
                            org.slf4j.LoggerFactory.getLogger(PaiementController.class).warn("Failed to record movement: {}", mvex.getMessage());
                        }
                    }
                }
            } catch (Exception inner) {
                org.slf4j.LoggerFactory.getLogger(PaiementController.class).warn("Failed to reverse caisse or record transaction: {}", inner.getMessage());
            }

            paiement.setAnnule(true);
            paiement.setAnnuleAt(java.time.LocalDateTime.now());
            paiement.setAnnulePar(user.getId());
            paiement.setAnnuleReason(body != null ? body.getOrDefault("reason", null) : null);
            paiementService.save(paiement);
            return ResponseEntity.ok(java.util.Map.of("id", paiement.getId(), "annule", true));
        } catch (Exception ex) {
            com.smboutique.api.util.TxUtils.annulerTransaction();
            return ResponseEntity.status(500).body(java.util.Map.of("error", "Internal server error"));
        }
    }
}
