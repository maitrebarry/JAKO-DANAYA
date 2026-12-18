package com.smboutique.api.controller;

import com.smboutique.api.model.CommandeClient;
import com.smboutique.api.service.CommandeClientService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import java.util.List;

@RestController
@RequestMapping("/api/commandes-clients")
@CrossOrigin(origins = "*")
public class CommandeClientController {

    private static final Logger logger = LoggerFactory.getLogger(CommandeClientController.class);

    @Autowired
    private CommandeClientService commandeClientService;

    @Autowired
    private com.smboutique.api.repository.CommandeClientRepository commandeClientRepository;

    @Autowired
    private com.smboutique.api.service.PdfService pdfService;

    @Autowired
    private com.smboutique.api.repository.StockRepository stockRepository;

    @Autowired
    private com.smboutique.api.repository.ProduitRepository produitRepository;

    @Autowired
    private com.smboutique.api.repository.ClientGrossisteRepository clientGrossisteRepository;

    @Autowired
    private com.smboutique.api.service.LigneCommandeClientService ligneCommandeClientService;

    @Autowired
    private com.smboutique.api.service.PaiementClientService paiementClientService;

    @Autowired
    private com.smboutique.api.service.UtilisateurService utilisateurService;

    @Autowired
    private com.smboutique.api.repository.CaisseRepository caisseRepository;

    @Autowired
    private com.smboutique.api.service.CaisseService caisseService;

    @Autowired
    private com.smboutique.api.service.CaisseTransactionService caisseTransactionService;

    @Autowired
    private com.smboutique.api.service.CaisseMovementService caisseMovementService;

    @Autowired
    private com.smboutique.api.service.MouvementService mouvementService;

    @Autowired
    private com.smboutique.api.repository.PaiementClientRepository paiementClientRepository;

    @Autowired
    private com.smboutique.api.repository.LivraisonRepository livraisonRepository;

    @Autowired
    private com.smboutique.api.repository.ProduitEmballageRepository produitEmballageRepository;

    private boolean peut(com.smboutique.api.model.Utilisateur user, String... permissions) {
        if (isSuperAdmin(user)) return true;
        for (String p : permissions) if (utilisateurService.hasPermission(user, p)) return true;
        return false;
    }

    /** Arrête une modification : intercepté par l'appelant, qui annule la transaction et renvoie le message. */
    private static org.springframework.web.server.ResponseStatusException refus(int status, String message) {
        return new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.valueOf(status), message);
    }

    private static Long longOf(Object v) {
        return v == null || String.valueOf(v).isBlank() ? null : Long.valueOf(String.valueOf(v));
    }

    private static Integer intOf(Object v) {
        return v == null || String.valueOf(v).isBlank() ? null : Integer.valueOf(new java.math.BigDecimal(String.valueOf(v)).intValue());
    }

    private static String produitNom(com.smboutique.api.model.LigneCommandeClient l) {
        return l.getProduit() != null && l.getProduit().getNomProduit() != null ? l.getProduit().getNomProduit() : "ce produit";
    }

    /** Emballage désigné par la ligne, ou null quand le produit n'en a qu'un (ancien champ du produit). */
    private com.smboutique.api.model.ProduitEmballage emballageDe(Object idEmballage, com.smboutique.api.model.Produit produit) {
        Long id = longOf(idEmballage);
        if (produit == null) return null;
        if (id != null) {
            com.smboutique.api.model.ProduitEmballage emb = produitEmballageRepository.findById(id).orElse(null);
            if (emb == null || emb.getProduit() == null || !emb.getProduit().getId().equals(produit.getId())) {
                throw refus(400, "Cet emballage n'appartient pas au produit " + produit.getNomProduit());
            }
            return emb;
        }
        if (produitEmballageRepository.findByProduitId(produit.getId()).size() > 1) {
            throw refus(400, "Veuillez préciser l'emballage pour " + produit.getNomProduit());
        }
        return null;
    }

    // Helper to get authenticated user
    private com.smboutique.api.model.Utilisateur getCurrentUser() {
        org.springframework.security.core.Authentication authentication = org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || authentication.getName() == null) {
            throw new RuntimeException("Utilisateur authentifié introuvable");
        }
        return utilisateurService.findByEmail(authentication.getName())
                .orElseThrow(() -> new RuntimeException("Utilisateur authentifié introuvable"));
    }

    // Parse a flexible set of datetime formats and preserve client's wall time when an offset is present
    private java.time.LocalDateTime parseToLocalDateTime(String dt) {
        if (dt == null) return null;
        logger.debug("Parsing datetime string: {}", dt);
        // If string has offset but lacks seconds (e.g. 2026-01-08T13:50+00:00), insert seconds for OffsetDateTime parsing
        if (dt.matches(".*T\\d{2}:\\d{2}(?:[+-].*|Z)$") && !dt.matches(".*T\\d{2}:\\d{2}:\\d{2}.*")) {
            String norm = dt.replaceAll("T(\\d{2}:\\d{2})(?=[Z+-])", "T$1:00");
            logger.debug("Normalized offset datetime to: {}", norm);
            try {
                return java.time.OffsetDateTime.parse(norm).toLocalDateTime();
            } catch (Exception e) {
                logger.debug("OffsetDateTime.parse(normalized) failed: {}", e.getMessage());
            }
        }

        try {
            // Try standard OffsetDateTime first (handles strings with offsets and seconds)
            return java.time.OffsetDateTime.parse(dt).toLocalDateTime();
        } catch (Exception e) {
            logger.debug("OffsetDateTime.parse failed: {}", e.getMessage());
        }

        // Build a flexible formatter that accepts optional seconds and optional offset
        try {
            java.time.format.DateTimeFormatter formatter = new java.time.format.DateTimeFormatterBuilder()
                    .appendPattern("yyyy-MM-dd'T'HH:mm")
                    .optionalStart().appendPattern(":ss").optionalEnd()
                    .optionalStart().appendOffset("ZZZZZ","Z").optionalEnd()
                    .toFormatter();
            java.time.temporal.TemporalAccessor ta = formatter.parse(dt);
            if (ta.isSupported(java.time.temporal.ChronoField.OFFSET_SECONDS)) {
                return java.time.OffsetDateTime.from(ta).toLocalDateTime();
            } else {
                return java.time.LocalDateTime.from(ta);
            }
        } catch (Exception e) {
            logger.debug("Formatter parse failed: {}", e.getMessage());
        }

        // fallback to common patterns
        try {
            return java.time.LocalDateTime.parse(dt);
        } catch (Exception e) {
            logger.debug("LocalDateTime.parse(dt) failed: {}", e.getMessage());
        }
        try {
            java.time.format.DateTimeFormatter fmt = java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
            return java.time.LocalDateTime.parse(dt.replace('T',' '), fmt);
        } catch (Exception e) {
            logger.debug("Fallback fmt parse failed: {}", e.getMessage());
        }
        return null;
    }

    private boolean isSuperAdmin(com.smboutique.api.model.Utilisateur user) {
        if (user == null) return false;
        return user.getRoles() != null && user.getRoles().stream().anyMatch(r -> "SUPERADMIN".equalsIgnoreCase(r.getName()));
    }

    @GetMapping
    public List<CommandeClient> getAllCommandeClients() {
        com.smboutique.api.model.Utilisateur current = getCurrentUser();
        if (isSuperAdmin(current)) {
            return commandeClientService.findAll();
        }
        if (current.getBoutique() == null) {
            return List.of();
        }
        return commandeClientService.findAllByBoutiqueId(current.getBoutique().getId());
    }

    @GetMapping("/boutique/{boutiqueId}")
    public List<CommandeClient> getAllCommandeClientsByBoutique(@PathVariable Long boutiqueId) {
        com.smboutique.api.model.Utilisateur current = getCurrentUser();
        if (!isSuperAdmin(current) && (current.getBoutique() == null || !current.getBoutique().getId().equals(boutiqueId))) {
            return List.of();
        }
        return commandeClientService.findAllByBoutiqueId(boutiqueId);
    }

    @GetMapping("/{id}")
    public ResponseEntity<CommandeClient> getCommandeClientById(@PathVariable Long id) {
        com.smboutique.api.model.Utilisateur current = getCurrentUser();
        if (isSuperAdmin(current)) {
            return commandeClientService.findById(id)
                    .map(ResponseEntity::ok)
                    .orElse(ResponseEntity.notFound().build());
        }
        if (current.getBoutique() == null) {
            return ResponseEntity.status(403).build();
        }
        return commandeClientService.findByIdAndBoutiqueId(id, current.getBoutique().getId())
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.notFound().build());
    }

    @GetMapping("/{id}/pdf")
    public void getCommandeClientPdf(@PathVariable Long id, jakarta.servlet.http.HttpServletResponse response) {
        try {
            com.smboutique.api.model.Utilisateur current = getCurrentUser();
            if (!isSuperAdmin(current)) {
                if (current.getBoutique() == null) { response.sendError(403); return; }
                boolean ok = commandeClientService.findByIdAndBoutiqueId(id, current.getBoutique().getId()).isPresent();
                if (!ok) { response.sendError(404); return; }
            }
            pdfService.writeCommandeClientPdf(id, response);
            try {
                Long userId = null;
                try {
                    var auth = org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication();
                    if (auth != null && auth.getName() != null) {
                        var u = utilisateurService.findByEmail(auth.getName()).orElse(null);
                        if (u != null) userId = u.getId();
                    }
                } catch (Exception ignore) {}
                var copt = commandeClientService.findById(id);
                if (copt.isPresent()) {
                    var c = copt.get();
                    Long boutiqueId = c.getBoutique() != null ? c.getBoutique().getId() : null;
                    Double montant = c.getTotal() != null ? Double.valueOf(c.getTotal()) : null;
                    mouvementService.log("DOCUMENT", "COMMANDE_CLIENT_PDF", "Génération PDF - COMMANDE CLIENT", id, boutiqueId, null, userId, montant);
                }
            } catch (Exception ignore) {}
        } catch (Exception e) {
            logger.error("getCommandeClientPdf error for id={}: {}", id, e.getMessage(), e);
            try {
                if (!response.isCommitted()) {
                    response.resetBuffer();
                    response.setStatus(500);
                    response.setContentType("application/json");
                    String msg = e.getMessage() != null ? e.getMessage() : "Erreur inconnue";
                    String body = "{\"error\":\"Erreur génération PDF commande client\",\"message\":\"" + msg.replace("\"", "\\\"") + "\"}";
                    response.getWriter().write(body);
                    response.getWriter().flush();
                }
            } catch (java.io.IOException ex) { /* ignore */ }
        }
    }

    @PostMapping
    public CommandeClient createCommandeClient(@RequestBody CommandeClient commandeClient) {
        com.smboutique.api.model.Utilisateur current = getCurrentUser();
        if (!peut(current, "COMMANDE_CREER", "VENTE_CREER")) {
            throw refus(403, "Permission insuffisante pour créer une commande");
        }
        commandeClient.setId(null);
        // Le montant payé ne vient que des paiements enregistrés.
        commandeClient.setPaie(0);
        if (!isSuperAdmin(current)) {
            commandeClient.setBoutique(current.getBoutique());
            commandeClient.setUtilisateur(current);
        }
        CommandeClient saved = commandeClientService.save(commandeClient);
        try {
            mouvementService.log("COMMANDE", "CREATION", "Commande client créée", saved.getId(), saved.getBoutique() != null ? saved.getBoutique().getId() : null, null, current.getId(), saved.getTotal() != null ? Double.valueOf(saved.getTotal()) : null);
        } catch (Exception e) { /* ignore logging errors */ }
        return saved;
    }

    @PutMapping("/{id}")
    @org.springframework.transaction.annotation.Transactional
    public ResponseEntity<?> updateCommandeClient(@PathVariable Long id, @RequestBody java.util.Map<String, Object> payload) {
        com.smboutique.api.model.Utilisateur current = getCurrentUser();
        if (!peut(current, "COMMANDE_MODIFIER", "VENTE_MODIFIER")) {
            return ResponseEntity.status(403).body(java.util.Map.of("error", "Permission insuffisante pour modifier une commande"));
        }
        CommandeClient commandeClient = commandeClientRepository.findByIdForUpdate(id).orElse(null);
        if (commandeClient == null) return ResponseEntity.notFound().build();
        Long boutiqueId = commandeClient.getBoutique() != null ? commandeClient.getBoutique().getId()
                : com.smboutique.api.security.BoutiqueAccess.boutiqueIdOf(commandeClient.getUtilisateur());
        if (!com.smboutique.api.security.BoutiqueAccess.canAccess(current, boutiqueId)) {
            return ResponseEntity.status(403).body(java.util.Map.of("error", "Accès refusé"));
        }
        try {
            if (payload.containsKey("reference")) commandeClient.setReference((String) payload.get("reference"));
            if (payload.containsKey("dateCommande") || payload.containsKey("dateVente")) {
                String dt = payload.containsKey("dateCommande") ? (String) payload.get("dateCommande") : (String) payload.get("dateVente");
                java.time.LocalDateTime parsed = parseToLocalDateTime(dt);
                if (parsed != null) commandeClient.setDateCommande(parsed);
                else if (dt != null) logger.warn("Could not parse dateCommande '{}' for commande id {}", dt, commandeClient.getId());
            }
            // "paie" est volontairement ignoré : l'écran web envoie toujours 0, ce qui effaçait les paiements reçus.
            if (intOf(payload.get("total")) != null) {
                int total = intOf(payload.get("total"));
                int dejaPaye = commandeClient.getPaie() != null ? commandeClient.getPaie() : 0;
                if (total < dejaPaye) throw refus(409, "Le total ne peut pas être inférieur au montant déjà payé (" + dejaPaye + ")");
                commandeClient.setTotal(total);
            }
            if (payload.get("client") instanceof java.util.Map<?, ?> c && c.get("id") != null) {
                clientGrossisteRepository.findById(longOf(c.get("id"))).ifPresent(commandeClient::setClient);
            }
            if (payload.get("produitsSelectionnes") instanceof java.util.List<?> list) {
                modifierLignes(commandeClient, list, boutiqueId, current);
            }

            CommandeClient saved = commandeClientRepository.saveAndFlush(commandeClient);
            try {
                mouvementService.log("COMMANDE", "MODIFICATION", "Commande client modifiée", saved.getId(), boutiqueId, null, current.getId(), saved.getTotal() != null ? Double.valueOf(saved.getTotal()) : null);
            } catch (Exception e) { /* ignore logging errors */ }
            return ResponseEntity.ok(saved);
        } catch (org.springframework.web.server.ResponseStatusException ex) {
            com.smboutique.api.util.TxUtils.annulerTransaction();
            return ResponseEntity.status(ex.getStatusCode()).body(java.util.Map.of("error", String.valueOf(ex.getReason())));
        } catch (Exception ex) {
            logger.error("Error while updating commande id {}", id, ex);
            com.smboutique.api.util.TxUtils.annulerTransaction();
            return ResponseEntity.status(500).body(java.util.Map.of("error", "Erreur lors de la modification de la commande. Aucune modification n'a été appliquée."));
        }
    }

    private void modifierLignes(CommandeClient commande, java.util.List<?> demandees, Long boutiqueId, com.smboutique.api.model.Utilisateur current) {
        if (commande.getLignes() == null) commande.setLignes(new java.util.ArrayList<>());
        boolean optionRevendeur = current.getBoutique() != null && Boolean.TRUE.equals(current.getBoutique().getOptionRevendeur());
        java.util.List<com.smboutique.api.model.LigneCommandeClient> restantes = new java.util.ArrayList<>(commande.getLignes());
        java.util.List<com.smboutique.api.model.LigneCommandeClient> nouvelles = new java.util.ArrayList<>();

        for (Object o : demandees) {
            if (!(o instanceof java.util.Map<?, ?> lm)) continue;
            Long ligneId = longOf(lm.get("ligneId"));
            com.smboutique.api.model.LigneCommandeClient ligne = ligneId == null ? null
                    : restantes.stream().filter(l -> ligneId.equals(l.getId())).findFirst().orElse(null);
            if (ligne != null) {
                restantes.remove(ligne);
            } else {
                ligne = new com.smboutique.api.model.LigneCommandeClient();
                ligne.setCommandeClient(commande);
                ligne.setQuantiteLivre(0);
                ligne.setProduit(produitDe(lm, boutiqueId));
                nouvelles.add(ligne);
            }

            Integer quantite;
            if (Boolean.TRUE.equals(lm.get("venteParConditionnement"))) {
                Integer nb = intOf(lm.get("quantiteConditionnement"));
                Object idEmballage = lm.get("id_emballage") != null ? lm.get("id_emballage")
                        : ligne.getEmballage() != null ? ligne.getEmballage().getId() : null;
                com.smboutique.api.model.ProduitEmballage emb = emballageDe(idEmballage, ligne.getProduit());
                Integer flat = ligne.getProduit() != null ? ligne.getProduit().getNombreUnitesParConditionnement() : null;
                int parEmballage = emb != null ? emb.getNombreUnites() : flat != null ? flat : 1;
                quantite = (nb == null ? 0 : nb) * parEmballage;
                ligne.setQuantiteConditionnement(nb);
                ligne.setEmballage(emb);
            } else {
                quantite = intOf(lm.get("quantite"));
                if (quantite == null) quantite = ligne.getQuantite();
                else if (!quantite.equals(ligne.getQuantite())) {
                    ligne.setQuantiteConditionnement(null);
                    ligne.setEmballage(null);
                }
            }
            if (quantite == null || quantite <= 0) throw refus(400, "Quantité invalide pour " + produitNom(ligne));
            int livre = ligne.getQuantiteLivre() != null ? ligne.getQuantiteLivre() : 0;
            if (quantite < livre) {
                throw refus(409, "La quantité de " + produitNom(ligne) + " ne peut pas être inférieure à la quantité déjà livrée (" + livre + ")");
            }
            ligne.setQuantite(quantite);

            Integer prix = intOf(lm.get("prix"));
            if (prix != null && prix < 0) throw refus(400, "Prix invalide pour " + produitNom(ligne));
            if (prix != null) ligne.setNewPrice(prix);
            Integer prixRevendeur = intOf(lm.get("prixRevendeur"));
            if (optionRevendeur && prixRevendeur != null && prixRevendeur >= 0) ligne.setPrixRevendeur(prixRevendeur);
            if (lm.get("priceMode") != null) {
                try { ligne.setPriceMode(com.smboutique.api.model.PriceMode.valueOf(String.valueOf(lm.get("priceMode")))); } catch (IllegalArgumentException ignore) { /* mode inconnu : inchangé */ }
            }
        }

        // Lignes absentes de la demande : supprimées, sauf si une livraison a déjà eu lieu.
        for (com.smboutique.api.model.LigneCommandeClient retiree : restantes) {
            if (retiree.getQuantiteLivre() != null && retiree.getQuantiteLivre() > 0) {
                throw refus(409, "Impossible de retirer " + produitNom(retiree) + " : une partie a déjà été livrée");
            }
        }
        commande.getLignes().removeAll(restantes);
        for (com.smboutique.api.model.LigneCommandeClient retiree : restantes) ligneCommandeClientService.deleteById(retiree.getId());
        commande.getLignes().addAll(nouvelles);
    }

    private com.smboutique.api.model.Produit produitDe(java.util.Map<?, ?> ligne, Long boutiqueId) {
        if (ligne.get("id_stock") != null) {
            com.smboutique.api.model.Stock s = stockRepository.findById(longOf(ligne.get("id_stock"))).orElseThrow(() -> refus(400, "Stock introuvable"));
            if (com.smboutique.api.security.BoutiqueAccess.isForeign(s, boutiqueId)) throw refus(403, "Ce stock n'appartient pas à la boutique de la commande");
            return s.getProduit();
        }
        Long produitId = longOf(ligne.get("produitId"));
        com.smboutique.api.model.Produit p = produitId == null ? null : produitRepository.findById(produitId).orElse(null);
        if (p == null) throw refus(400, "Produit introuvable");
        if (boutiqueId != null && stockRepository.findFirstByProduitIdAndBoutiqueIdAndMagasinIsNull(produitId, boutiqueId).isEmpty()) {
            throw refus(403, "Ce produit n'appartient pas à la boutique de la commande");
        }
        return p;
    }

    // Enregistrer un paiement pour une commande client (créé un PaiementClient et met à jour le champ paie de la commande)
    @PostMapping("/{id}/paiement")
    @org.springframework.transaction.annotation.Transactional
    public ResponseEntity<?> enregistrerPaiement(@PathVariable Long id, @RequestBody PaiementRequest request) {
        try {
            int montant = request.getMontant() != null ? request.getMontant() : 0;
            logger.info("Paiement client incoming: commandeId={}, montant={}", id, montant);
            // Permission check: require PAIEMENT_CREER or SUPERADMIN
            org.springframework.security.core.Authentication authentication = org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication();
            if (authentication == null || authentication.getName() == null) {
                return ResponseEntity.status(403).body(java.util.Map.of("error", "Accès refusé"));
            }
            com.smboutique.api.model.Utilisateur current = utilisateurService.findByEmail(authentication.getName()).orElse(null);
            boolean isSuperAdmin = current != null && current.getRoles() != null && current.getRoles().stream().anyMatch(r -> "SUPERADMIN".equalsIgnoreCase(r.getName()));
            if (!isSuperAdmin && (current == null || !utilisateurService.hasPermission(current, "PAIEMENT_CREER"))) {
                logger.warn("Unauthorized payment creation attempt by {} for commandeId={}", authentication.getName(), id);
                return ResponseEntity.status(403).body(java.util.Map.of("error", "Accès refusé : permission PAIEMENT_CREER requise."));
            }

            // Lock the commande row for the duration of the transaction: without this, two
            // concurrent payments (double-click, or two staff members recording a payment at the
            // same time) could both read the same "paie" value, both pass the overpayment check,
            // and the second save would silently overwrite the first's update to cmd.paie — even
            // though both payments were correctly credited to the caisse. That desyncs "amount paid
            // on the order" from "amount actually received", which can cause double-billing or a
            // commande client that never shows as fully paid.
            java.util.Optional<CommandeClient> cmdOpt = commandeClientRepository.findByIdForUpdate(id);
            if (!cmdOpt.isPresent()) return ResponseEntity.notFound().build();
            CommandeClient cmd = cmdOpt.get();
            if (!com.smboutique.api.security.BoutiqueAccess.canAccess(current, cmd.getBoutique())) {
                return ResponseEntity.status(403).body(java.util.Map.of("error", "Accès refusé"));
            }

            Integer paieExistante = cmd.getPaie() != null ? cmd.getPaie() : 0;
            Integer totalCommande = cmd.getTotal() != null ? cmd.getTotal() : 0;
            if (montant <= 0) return ResponseEntity.badRequest().body(java.util.Map.of("error", "Montant invalide"));
            if (paieExistante + montant > totalCommande) return ResponseEntity.badRequest().body(java.util.Map.of("error", "Montant dépasse le total de la commande"));

            // Persist a PaiementClient record for historization
            // Compute client's local date/time from provided date and timezoneOffsetMinutes (if any)
            java.time.LocalDateTime clientLocalDateTime = null;
            if (request.getDate() != null && !request.getDate().trim().isEmpty()) {
                try {
                    String dr = request.getDate();
                    if (dr.contains("T") && (dr.endsWith("Z") || dr.matches(".*[+-]\\d{2}:?\\d{2}$"))) {
                        java.time.Instant inst;
                        try {
                            inst = java.time.Instant.parse(dr);
                        } catch (Exception e) {
                            inst = java.time.OffsetDateTime.parse(dr).toInstant();
                        }
                        if (request.getTimezoneOffsetMinutes() != null) {
                            int off = request.getTimezoneOffsetMinutes();
                            java.time.ZoneOffset zo = java.time.ZoneOffset.ofTotalSeconds(-off * 60);
                            clientLocalDateTime = java.time.LocalDateTime.ofInstant(inst, zo);
                        } else {
                            clientLocalDateTime = java.time.LocalDateTime.ofInstant(inst, java.time.ZoneId.systemDefault());
                        }
                    } else {
                        try {
                            java.time.format.DateTimeFormatter fmt = java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm:ss");
                            clientLocalDateTime = java.time.LocalDateTime.parse(dr, fmt);
                        } catch (Exception ex2) {
                            clientLocalDateTime = java.time.LocalDateTime.now();
                        }
                    }
                } catch (Exception ex) {
                    clientLocalDateTime = java.time.LocalDateTime.now();
                }
            } else {
                clientLocalDateTime = java.time.LocalDateTime.now();
            }

            com.smboutique.api.model.PaiementClient paiement = new com.smboutique.api.model.PaiementClient();
            paiement.setMontantPaye(montant);
            // Generate a server-side payment reference consistent with the client's local time
            String generatedRef = "PAY-" + clientLocalDateTime.format(java.time.format.DateTimeFormatter.ofPattern("yyyyMMdd")) + "-" + clientLocalDateTime.format(java.time.format.DateTimeFormatter.ofPattern("HHmmss"));
            // Use a server-generated reference based on client's local time for consistency
            paiement.setReference(generatedRef);
            paiement.setDatePaie(clientLocalDateTime);
            paiement.setCommandeClient(cmd);

            // Enforce a caisse reference: payment must go to a caisse (transactional requirement)
            if (request.getReferenceCaisse() == null || request.getReferenceCaisse().trim().isEmpty()) {
                return ResponseEntity.badRequest().body(java.util.Map.of("error", "Référence de caisse requise. Veuillez créer et ouvrir une caisse pour la boutique avant d'enregistrer un paiement."));
            }

            String refC = request.getReferenceCaisse().trim();
            // Prefer boutique-scoped lookup to avoid NonUniqueResultException
            Long boutiqueIdForSearch = cmd.getBoutique() != null ? cmd.getBoutique().getId() : null;
            java.util.Optional<com.smboutique.api.model.Caisse> maybeCaisseByRef;
            if (boutiqueIdForSearch != null) {
                maybeCaisseByRef = caisseRepository.findFirstByReferenceAndBoutiqueIdOrderByIdDesc(refC, boutiqueIdForSearch);
            } else {
                // If commande has no boutique (defensive), try to resolve unambiguously
                java.util.List<com.smboutique.api.model.Caisse> allWithRef = caisseRepository.findAllByReference(refC);
                if (allWithRef.size() == 1) {
                    maybeCaisseByRef = java.util.Optional.of(allWithRef.get(0));
                } else if (allWithRef.size() > 1) {
                    logger.warn("Reference de caisse ambigue ({}). {} caisses trouvées. CommandeId={}", refC, allWithRef.size(), cmd.getId());
                    return ResponseEntity.badRequest().body(java.util.Map.of("error", "Référence de caisse ambiguë. Plusieurs caisses partagent ce numéro — contactez l'administrateur pour dédoublonner ou spécifier la bonne caisse."));
                } else {
                    maybeCaisseByRef = java.util.Optional.empty();
                }
            }

            if (maybeCaisseByRef.isEmpty()) {
                // Fallback: check if multiple caisses exist with same reference to provide a helpful error
                java.util.List<com.smboutique.api.model.Caisse> allWithRef = caisseRepository.findAllByReference(refC);
                if (allWithRef.size() > 1) {
                    logger.warn("Reference de caisse ambigue ({}). {} caisses trouvées. CommandeId={}", refC, allWithRef.size(), cmd.getId());
                    return ResponseEntity.badRequest().body(java.util.Map.of("error", "Référence de caisse ambiguë. Plusieurs caisses partagent ce numéro — contactez l'administrateur pour dédoublonner ou spécifier la bonne caisse."));
                }
                return ResponseEntity.badRequest().body(java.util.Map.of("error", "Caisse introuvable pour la référence fournie."));
            }
            com.smboutique.api.model.Caisse caisseByRef = maybeCaisseByRef.get();
            if (cmd.getBoutique() == null || caisseByRef.getBoutique() == null || !caisseByRef.getBoutique().getId().equals(cmd.getBoutique().getId())) {
                return ResponseEntity.status(403).body(java.util.Map.of("error", "La caisse sélectionnée n'appartient pas à la boutique de la commande."));
            }

            // Lock caisse before reading/updating montantTotal to avoid lost updates
            com.smboutique.api.model.Caisse caisseByRefLocked = caisseByRef;
            if (caisseByRef.getId() != null) {
                caisseByRefLocked = caisseRepository.findByIdForUpdate(caisseByRef.getId()).orElse(caisseByRef);
            }

            String sRef = caisseByRefLocked.getStatut() == null ? "" : caisseByRefLocked.getStatut().toUpperCase();
            if (!(sRef.contains("OUVERTE") || sRef.contains("OPEN") || sRef.contains("ACT"))) {
                return ResponseEntity.badRequest().body(java.util.Map.of("error", "La caisse sélectionnée n'est pas ouverte. Ouvrez la caisse avant d'enregistrer des paiements."));
            }

            paiement.setReferenceCaisse(refC);
            paiement.setCommandeClient(cmd);

            // Save paiement via service first so we have an id for the transaction
            com.smboutique.api.model.PaiementClient savedPaiement = paiementClientService.save(paiement);

            // Update caisse montantTotal and create a transaction CREDIT using the provided reference
            com.smboutique.api.model.Caisse caisse = caisseByRefLocked;
            Integer cur = caisse.getMontantTotal() != null ? caisse.getMontantTotal() : 0;
            Integer before = cur;
            caisse.setMontantTotal(cur + montant);
            caisse = caisseService.save(caisse);

            // record simplified transaction
            com.smboutique.api.model.CaisseTransaction tx = new com.smboutique.api.model.CaisseTransaction();
            tx.setType(com.smboutique.api.model.CaisseTransaction.TransactionType.CREDIT);
            tx.setMontant(montant);
            tx.setPaiementId(savedPaiement.getId());
            tx.setCommandeId(cmd.getId());
            try {
                org.springframework.security.core.Authentication auth = org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication();
                if (auth != null && auth.getName() != null) {
                    com.smboutique.api.model.Utilisateur u = utilisateurService.findByEmail(auth.getName()).orElse(null);
                    if (u != null) tx.setUserId(u.getId());
                }
            } catch (Exception ux) {}
            tx.setReferenceCaisse(refC);
            tx.setBoutiqueId(cmd.getBoutique() != null ? cmd.getBoutique().getId() : null);
            tx.setRaison(request.getReference() != null ? request.getReference() : "Paiement commande client");
            caisseTransactionService.save(tx);

            // record detailed movement for audit
            com.smboutique.api.model.CaisseMovement mv = new com.smboutique.api.model.CaisseMovement();
            mv.setType(com.smboutique.api.model.CaisseMovement.MovementType.CREDIT);
            mv.setMontant(montant);
            mv.setBalanceBefore(before);
            mv.setBalanceAfter(caisse.getMontantTotal());
            mv.setPaiementId(savedPaiement.getId());
            mv.setCommandeId(cmd.getId());
            mv.setUserId(tx.getUserId());
            mv.setReferenceCaisse(refC);
            mv.setBoutiqueId(cmd.getBoutique() != null ? cmd.getBoutique().getId() : null);
            mv.setRaison(request.getReference() != null ? request.getReference() : "Paiement commande client");
            caisseMovementService.save(mv);

            // update commande paie and persist (transactional scope - will commit with above)
            cmd.setPaie(paieExistante + montant);
            com.smboutique.api.model.CommandeClient savedCmd = commandeClientService.save(cmd);

            try {
                mouvementService.log("PAIEMENT", "COMMANDE_CLIENT", "Paiement reçu pour commande client", cmd.getId(), cmd.getBoutique() != null ? cmd.getBoutique().getId() : null, null, current != null ? current.getId() : null, Double.valueOf(montant));
            } catch (Exception e) { /* ignore logging errors */ }

            ResponseEntity.BodyBuilder builder = ResponseEntity.ok();
            builder.header("X-Caisse-Updated", String.valueOf(true));
            builder.header("X-Caisse-Total", String.valueOf(caisse.getMontantTotal()));
            return builder.body(savedCmd);
        } catch (org.springframework.dao.DataAccessException ex) {
            logger.error("Erreur DAO lors de l'enregistrement du paiement ou de la mise à jour de la caisse: {}", ex.getMessage(), ex);
            // Ensure transaction is marked for rollback
            try { org.springframework.transaction.interceptor.TransactionAspectSupport.currentTransactionStatus().setRollbackOnly(); } catch (Exception t) { /* ignore */ }
            // If the root cause is a NonUniqueResultException, return a helpful 400 explaining duplicate caisse references
            Throwable root = org.apache.commons.lang3.exception.ExceptionUtils.getRootCause(ex);
            if (root != null && root.getClass().getName().contains("NonUniqueResultException")) {
                logger.warn("Detected NonUniqueResultException while saving payment — likely duplicate caisse references. CommandeId={}", id);
                return ResponseEntity.badRequest().body(java.util.Map.of("error", "Référence de caisse ambiguë. Plusieurs caisses partagent ce numéro — contactez l'administrateur pour dédoublonner ou spécifier la bonne caisse."));
            }
            return ResponseEntity.status(500).body(java.util.Map.of("error", "Erreur serveur lors de l'enregistrement du paiement. Aucune modification n'a été appliquée."));
        } catch (RuntimeException ex) {
            logger.error("Erreur runtime lors de l'enregistrement du paiement ou de la mise à jour de la caisse: {}", ex.getMessage(), ex);
            try { org.springframework.transaction.interceptor.TransactionAspectSupport.currentTransactionStatus().setRollbackOnly(); } catch (Exception t) { /* ignore */ }
            return ResponseEntity.status(500).body(java.util.Map.of("error", "Erreur serveur lors de l'enregistrement du paiement. Aucune modification n'a été appliquée."));
        } catch (Exception ex) {
            logger.error("Erreur inattendue lors de l'enregistrement du paiement: {}", ex.getMessage(), ex);
            try { org.springframework.transaction.interceptor.TransactionAspectSupport.currentTransactionStatus().setRollbackOnly(); } catch (Exception t) { /* ignore */ }
            return ResponseEntity.status(500).body(java.util.Map.of("error", "Erreur interne"));
        }
    }

    public static class PaiementRequest {
        private Integer montant;
        private String reference;
        private String date;
        private Integer timezoneOffsetMinutes;

        public Integer getMontant() { return montant; }
        public void setMontant(Integer montant) { this.montant = montant; }
        public String getReference() { return reference; }
        public void setReference(String reference) { this.reference = reference; }
        public String getDate() { return date; }
        public void setDate(String date) { this.date = date; }
        public Integer getTimezoneOffsetMinutes() { return timezoneOffsetMinutes; }
        public void setTimezoneOffsetMinutes(Integer timezoneOffsetMinutes) { this.timezoneOffsetMinutes = timezoneOffsetMinutes; }
        private String referenceCaisse;
        public String getReferenceCaisse() { return referenceCaisse; }
        public void setReferenceCaisse(String referenceCaisse) { this.referenceCaisse = referenceCaisse; }
    }

    @DeleteMapping("/{id}")
    @org.springframework.transaction.annotation.Transactional
    public ResponseEntity<?> deleteCommandeClient(@PathVariable Long id) {
        com.smboutique.api.model.Utilisateur user = getCurrentUser();
        if (!peut(user, "COMMANDE_SUPPRIMER")) {
            return ResponseEntity.status(403).body(java.util.Map.of("error", "Permission insuffisante pour supprimer une commande"));
        }
        CommandeClient commande = commandeClientRepository.findByIdForUpdate(id).orElse(null);
        if (commande == null) return ResponseEntity.notFound().build();
        Long boutiqueId = commande.getBoutique() != null ? commande.getBoutique().getId()
                : com.smboutique.api.security.BoutiqueAccess.boutiqueIdOf(commande.getUtilisateur());
        if (!com.smboutique.api.security.BoutiqueAccess.canAccess(user, boutiqueId)) {
            return ResponseEntity.status(403).body(java.util.Map.of("error", "Accès refusé"));
        }
        try {
            if (livraisonRepository.countByCommandeClientId(id) > 0) {
                throw refus(409, "Cette commande a des livraisons enregistrées : elle ne peut pas être supprimée");
            }
            java.util.List<com.smboutique.api.model.PaiementClient> paiements = paiementClientService.findByCommandeClientId(id);
            for (com.smboutique.api.model.PaiementClient p : paiements) {
                if (!Boolean.TRUE.equals(p.getAnnule())) rembourser(p, commande, boutiqueId, user);
            }
            // Les montants restent tracés dans le journal de caisse et les mouvements.
            paiementClientRepository.deleteAll(paiements);
            paiementClientRepository.flush();
            commandeClientService.deleteById(id);
            commandeClientRepository.flush();
        } catch (org.springframework.web.server.ResponseStatusException ex) {
            com.smboutique.api.util.TxUtils.annulerTransaction();
            return ResponseEntity.status(ex.getStatusCode()).body(java.util.Map.of("error", String.valueOf(ex.getReason())));
        }
        try { mouvementService.log("COMMANDE", "SUPPRESSION", "Commande client supprimée", id, boutiqueId, null, user.getId(), null); } catch (Exception e) { /* ignore */ }
        return ResponseEntity.ok().build();
    }

    /** Retire de la caisse un paiement reçu, avant la suppression de sa commande. */
    private void rembourser(com.smboutique.api.model.PaiementClient p, CommandeClient commande, Long boutiqueId, com.smboutique.api.model.Utilisateur user) {
        int montant = p.getMontantPaye() != null ? p.getMontantPaye() : 0;
        String refC = p.getReferenceCaisse() == null ? "" : p.getReferenceCaisse().trim();
        if (montant > 0 && !refC.isEmpty()) {
            com.smboutique.api.model.Caisse caisse = caisseRepository.findFirstByReferenceAndBoutiqueIdOrderByIdDesc(refC, boutiqueId)
                    .flatMap(c -> caisseRepository.findByIdForUpdate(c.getId()))
                    .orElseThrow(() -> refus(409, "Caisse " + refC + " introuvable : le paiement ne peut pas être remboursé"));
            int avant = caisse.getMontantTotal() != null ? caisse.getMontantTotal() : 0;
            if (avant < montant) {
                throw refus(409, "Solde insuffisant dans la caisse " + refC + " pour rembourser le paiement (" + avant + " disponible, " + montant + " à rembourser)");
            }
            caisse.setMontantTotal(avant - montant);
            caisseService.save(caisse);

            com.smboutique.api.model.CaisseTransaction tx = new com.smboutique.api.model.CaisseTransaction();
            tx.setType(com.smboutique.api.model.CaisseTransaction.TransactionType.REVERSAL);
            tx.setMontant(montant);
            tx.setPaiementId(p.getId());
            tx.setCommandeId(commande.getId());
            tx.setUserId(user.getId());
            tx.setReferenceCaisse(refC);
            tx.setBoutiqueId(boutiqueId);
            tx.setRaison("Annulation commande supprimée");
            caisseTransactionService.save(tx);

            com.smboutique.api.model.CaisseMovement mv = new com.smboutique.api.model.CaisseMovement();
            mv.setType(com.smboutique.api.model.CaisseMovement.MovementType.REVERSAL);
            mv.setMontant(montant);
            mv.setBalanceBefore(avant);
            mv.setBalanceAfter(avant - montant);
            mv.setPaiementId(p.getId());
            mv.setCommandeId(commande.getId());
            mv.setUserId(user.getId());
            mv.setReferenceCaisse(refC);
            mv.setBoutiqueId(boutiqueId);
            mv.setRaison("Annulation commande supprimée");
            caisseMovementService.save(mv);
        }
        try { mouvementService.log("PAIEMENT", "ANNULATION", "Annulation de paiement", commande.getId(), boutiqueId, null, user.getId(), Double.valueOf(montant)); } catch (Exception e) { /* ignore logging errors */ }
    }
}
