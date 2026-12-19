package com.smboutique.api.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.smboutique.api.model.*;
import com.smboutique.api.repository.*;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Cloisonnement des boutiques et cohérence stock / caisse lors des annulations, suppressions et modifications. */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class CorrectionsSystemeTest {

    private static final List<String> PERMISSIONS = List.of("VENTE_CREER", "VENTE_LECTURE", "VENTE_MODIFIER", "VENTE_SUPPRIMER",
            "COMMANDE_CREER", "COMMANDE_LECTURE", "COMMANDE_MODIFIER", "COMMANDE_SUPPRIMER", "PAIEMENT_CREER", "PAIEMENT_LECTURE",
            "PAIEMENT_ANNULATION", "PAIEMENT_SUPPRESSION", "LIVRAISON_ECRITURE", "LIVRAISON_LECTURE", "RECEPTION_CREER",
            "RECEPTION_ANNULATION", "RECEPTION_SUPPRESSION", "UTILISATEUR_GERER", "UTILISATEUR_LECTURE", "UTILISATEUR_MODIFIER");

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper json;
    @Autowired private EntityManager em;
    @Autowired private PermissionRepository permissionRepository;
    @Autowired private RoleRepository roleRepository;
    @Autowired private UtilisateurRepository utilisateurRepository;

    private Boutique a;
    private Boutique b;
    private Utilisateur agentA;
    private Utilisateur agentB;
    private Produit produit;
    private Stock stock;
    private Caisse caisse;

    @BeforeEach
    void setUp() {
        a = boutique("A");
        b = boutique("B");
        agentA = utilisateur("agent-a@test.local", a);
        agentB = utilisateur("agent-b@test.local", b);
        produit = new Produit();
        produit.setNomProduit("Riz");
        produit.setPrixAchat(500);
        produit.setPrixDetail(1000);
        em.persist(produit);
        stock = stock(produit, a, 10, "500");
        caisse = caisse(a, "C-A", 0);
        caisse(b, "C-A", 0); // même référence dans une autre boutique
        em.flush();
    }

    // ---------- cloisonnement et sécurité

    @Test
    void profilSansConnexion_repond401() throws Exception {
        mockMvc.perform(get("/api/auth/me")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/auth/me").header("Authorization", "Bearer perime")).andExpect(status().isUnauthorized());
    }

    @Test
    void donneesDUneAutreBoutique_inaccessibles() throws Exception {
        long vente = vendre(2, 0);
        long commande = commanderClient(3);
        for (String url : List.of("/api/ventes/" + vente, "/api/commandes-clients/" + commande, "/api/stocks/" + stock.getId(),
                "/api/caisses/" + caisse.getId(), "/api/commandes-clients/" + commande + "/pdf", "/api/ventes?boutiqueId=" + a.getId())) {
            appel(agentB, get(url), null).andExpect(status().isForbidden());
        }
        appel(agentB, delete("/api/ventes/" + vente), null).andExpect(status().isForbidden());
        appel(agentB, put("/api/commandes-clients/" + commande), Map.of("total", 1)).andExpect(status().isForbidden());
        appel(agentA, get("/api/ventes/" + vente), null).andExpect(status().isOk());
        assertThat(lire(appel(agentB, get("/api/ventes"), null))).isEmpty();
        assertThat(lire(appel(agentA, get("/api/ventes"), null))).hasSize(1);
    }

    @Test
    void produitDUneAutreBoutique_niModifiable_niRattachableASonMagasin() throws Exception {
        for (String nom : List.of("PRODUIT_MODIFIER", "PRODUIT_SUPPRIMER", "INVENTAIRE_CREER", "INVENTAIRE_MODIFIER")) {
            Permission p = permissionRepository.findByName(nom).orElseGet(() -> {
                Permission x = new Permission();
                x.setName(nom);
                return permissionRepository.save(x);
            });
            agentA.getPermissions().add(p);
            agentB.getPermissions().add(p);
        }
        Magasin magasinA = magasin(a);
        Magasin magasinB = magasin(b);
        em.flush();
        long id = produit.getId();

        appel(agentB, champs(put("/api/produits/" + id), "Volé", null), null).andExpect(status().isForbidden());
        appel(agentB, delete("/api/produits/" + id), null).andExpect(status().isForbidden());

        // Rattacher le produit à sa propre boutique le rendrait modifiable.
        appel(agentB, post("/api/stocks"), Map.of("produit", Map.of("id", id), "quantiteDisponible", 0));
        appel(agentB, post("/api/stocks/assign"), Map.of("produitId", id, "magasinId", magasinB.getId())).andExpect(status().isForbidden());
        appel(agentB, post("/api/magasins/" + magasinB.getId() + "/assign-products"), Map.of("productIds", List.of(id))).andExpect(status().isForbidden());
        // Et l'on ne dépose pas son produit chez un autre.
        appel(agentA, champs(put("/api/produits/" + id), "Riz", null).param("magasinIds", magasinB.getId().toString()), null)
                .andExpect(status().isForbidden());
        // Un numéro glissé dans la création ne doit pas écraser le stock existant d'un autre.
        appel(agentB, post("/api/stocks"), Map.of("id", stock.getId(), "quantiteDisponible", 0));
        em.flush();
        em.clear();
        assertThat(stockActuel().getProduit().getId()).isEqualTo(id);
        assertThat(quantite()).isEqualTo(10);
        assertThat(em.createQuery("select count(s) from Stock s where s.produit.id = :p", Long.class).setParameter("p", id).getSingleResult()).isEqualTo(1);

        // Chez soi, tout continue de fonctionner.
        appel(agentA, post("/api/magasins/" + magasinA.getId() + "/assign-products"), Map.of("productIds", List.of(id))).andExpect(status().isOk());
        appel(agentA, champs(put("/api/produits/" + id), "Riz long", null).param("magasinIds", magasinA.getId().toString()), null).andExpect(status().isOk());
        appel(agentA, post("/api/stocks/assign"), Map.of("produitId", id, "magasinId", magasin(a).getId())).andExpect(status().isCreated());
    }

    private Magasin magasin(Boutique x) {
        Magasin m = new Magasin();
        m.setNom("Dépôt " + x.getNom());
        m.setBoutique(x);
        em.persist(m);
        em.flush();
        return m;
    }

    @Test
    void sansConnexion_lesDocumentsSontRefuses() throws Exception {
        long commande = commanderClient(1);
        int s = mockMvc.perform(get("/api/commandes-clients/" + commande + "/pdf")).andReturn().getResponse().getStatus();
        assertThat(s).isIn(401, 403);
    }

    @Test
    void motDePasse_jamaisRenvoye() throws Exception {
        agentA.setMotDePasse("$2a$secret-hash");
        agentA.setResetToken("jeton-secret");
        em.flush();
        long vente = vendre(1, 0);
        for (String url : List.of("/api/ventes/" + vente, "/api/utilisateurs", "/api/utilisateurs/" + agentA.getId())) {
            assertThat(appel(agentA, get(url), null).andReturn().getResponse().getContentAsString())
                    .doesNotContain("secret-hash").doesNotContain("jeton-secret");
        }
    }

    @Test
    void unGerantNePeutPasDonnerLeRoleSuperadmin() throws Exception {
        Role superAdmin = roleRepository.findByName("SUPERADMIN").orElseGet(() -> {
            Role r = new Role();
            r.setName("SUPERADMIN");
            return roleRepository.save(r);
        });
        em.flush();
        // Rôle désigné par son seul identifiant : le nom était auparavant cru sur parole.
        appel(agentA, put("/api/utilisateurs/" + agentA.getId()), Map.of("email", agentA.getEmail(), "nom", "X",
                "roles", List.of(Map.of("id", superAdmin.getId(), "name", "CAISSIER"))));
        em.flush();
        em.clear();
        Set<Role> roles = utilisateurRepository.findById(agentA.getId()).orElseThrow().getRoles();
        assertThat(roles == null ? List.of() : roles.stream().map(Role::getName).toList()).doesNotContain("SUPERADMIN");
    }

    // ---------- ventes

    @Test
    void supprimerUneVente_remetLeStockEtLaCaisse() throws Exception {
        long vente = vendre(3, 500);
        assertThat(quantite()).isEqualTo(7);
        assertThat(solde()).isEqualTo(2500);
        appel(agentA, delete("/api/ventes/" + vente), null).andExpect(status().isOk());
        assertThat(quantite()).isEqualTo(10);
        assertThat(solde()).isZero();
        appel(agentA, delete("/api/ventes/" + vente), null).andExpect(status().isNotFound());
    }

    @Test
    void supprimerUneVente_caisseVide_refuseSansRienChanger() throws Exception {
        long vente = vendre(3, 0);
        caisse.setMontantTotal(100);
        appel(agentA, delete("/api/ventes/" + vente), null).andExpect(status().isConflict());
    }

    // ---------- commandes clients

    @Test
    void modifierUneCommande_conserveLeMontantPaye() throws Exception {
        long commande = commanderClient(3);
        payer(commande, 1000).andExpect(status().isOk());
        long ligne = ligneId(commande);
        Map<String, Object> maj = new HashMap<>(Map.of("total", 4000, "paie", 0,
                "produitsSelectionnes", List.of(Map.of("ligneId", ligne, "id_stock", stock.getId(), "quantite", 4, "prix", 1000))));
        appel(agentA, put("/api/commandes-clients/" + commande), maj).andExpect(status().isOk());
        em.flush();
        em.clear();
        CommandeClient c = em.find(CommandeClient.class, commande);
        assertThat(c.getPaie()).isEqualTo(1000);
        assertThat(c.getTotal()).isEqualTo(4000);
        assertThat(c.getLignes()).singleElement().satisfies(l -> {
            assertThat(l.getId()).isEqualTo(ligne);
            assertThat(l.getQuantite()).isEqualTo(4);
        });
        appel(agentA, put("/api/commandes-clients/" + commande), Map.of("total", 500)).andExpect(status().isConflict());
    }

    @Test
    void modifierUneCommande_remplaceUneLigne() throws Exception {
        long commande = commanderClient(3);
        Produit huile = new Produit();
        huile.setNomProduit("Huile");
        huile.setPrixAchat(700);
        em.persist(huile);
        Stock stockHuile = stock(huile, a, 5, "700");
        em.flush();
        appel(agentA, put("/api/commandes-clients/" + commande), Map.of("total", 2000,
                "produitsSelectionnes", List.of(Map.of("id_stock", stockHuile.getId(), "quantite", 2, "prix", 1000)))).andExpect(status().isOk());
        em.flush();
        em.clear();
        assertThat(em.find(CommandeClient.class, commande).getLignes()).singleElement()
                .satisfies(l -> assertThat(l.getProduit().getNomProduit()).isEqualTo("Huile"));
    }

    @Test
    void livraison_pasPlusQueCommande_etAnnulationRemetLeStock() throws Exception {
        long commande = commanderClient(3);
        long ligne = ligneId(commande);
        long livraison = lire(livrer(commande, ligne, 2).andExpect(status().isOk())).get("id").asLong();
        assertThat(quantite()).isEqualTo(8);
        // quantité commandée en dessous du livré
        appel(agentA, put("/api/commandes-clients/" + commande), Map.of("produitsSelectionnes",
                List.of(Map.of("ligneId", ligne, "quantite", 1, "prix", 1000)))).andExpect(status().isConflict());
        appel(agentA, delete("/api/commandes-clients/" + commande), null).andExpect(status().isConflict());
        appel(agentA, post("/api/livraisons/" + livraison + "/cancel"), Map.of()).andExpect(status().isOk());
        assertThat(quantite()).isEqualTo(10);
        assertThat(em.find(LigneCommandeClient.class, ligne).getQuantiteLivre()).isZero();
        appel(agentA, post("/api/livraisons/" + livraison + "/cancel"), Map.of()).andExpect(status().isBadRequest());
        assertThat(quantite()).isEqualTo(10);
    }

    @Test
    void livraisonSuperieureALaCommande_refusee() throws Exception {
        long commande = commanderClient(3);
        livrer(commande, ligneId(commande), 4).andExpect(status().is5xxServerError());
    }

    @Test
    void annulerUnPaiement_debiteLaBonneCaisse() throws Exception {
        long commande = commanderClient(3);
        payer(commande, 1000).andExpect(status().isOk());
        assertThat(solde()).isEqualTo(1000);
        Long paiement = em.createQuery("select p.id from PaiementClient p", Long.class).getSingleResult();
        appel(agentB, post("/api/paiements-clients/" + paiement + "/cancel"), Map.of()).andExpect(status().isForbidden());
        appel(agentA, delete("/api/paiements-clients/" + paiement), null).andExpect(status().isConflict());
        appel(agentA, post("/api/paiements-clients/" + paiement + "/cancel"), Map.of()).andExpect(status().isOk());
        assertThat(solde()).isZero();
        assertThat(em.find(CommandeClient.class, commande).getPaie()).isZero();
    }

    @Test
    void supprimerUneCommandePayee_rembourseLaCaisse() throws Exception {
        long commande = commanderClient(3);
        payer(commande, 1000).andExpect(status().isOk());
        appel(agentA, delete("/api/commandes-clients/" + commande), null).andExpect(status().isOk());
        assertThat(solde()).isZero();
        assertThat(em.createQuery("select count(p) from PaiementClient p", Long.class).getSingleResult()).isZero();
    }

    // ---------- réceptions fournisseurs

    @Test
    void annulerUneReception_garde_lesVentesFaitesDepuis() throws Exception {
        CommandeFournisseur commande = commanderFournisseur(stock, 10, 800);
        long reception = recevoir(commande, 10);
        assertThat(quantite()).isEqualTo(20);
        appel(agentA, get("/api/receptions/" + reception + "/detail"), null).andExpect(status().isOk());
        appel(agentB, get("/api/receptions/" + reception + "/detail"), null).andExpect(status().isForbidden());
        assertThat(stockActuel().getCostAverage()).isEqualByComparingTo("650");
        produit.setPrixDetail(1000);
        vendre(4, 0);
        assertThat(quantite()).isEqualTo(16);

        appel(agentA, post("/api/receptions/" + reception + "/cancel"), Map.of()).andExpect(status().isOk());
        assertThat(quantite()).isEqualTo(6); // 10 au départ - 4 vendus
        assertThat(stockActuel().getCostAverage()).isEqualByComparingTo("500");
        assertThat(stockActuel().getProduit().getPrixAchat()).isEqualTo(500);
        assertThat(em.createQuery("select l.quantiteLivre from LigneCommande l", Integer.class).getSingleResult()).isZero();
    }

    @Test
    void annulerUneReception_marchandiseDejaVendue_refuse() throws Exception {
        long reception = recevoir(commanderFournisseur(stock, 10, 500), 10);
        stockActuel().setQuantiteDisponible(4);
        em.flush();
        appel(agentA, post("/api/receptions/" + reception + "/cancel"), Map.of()).andExpect(status().isConflict());
    }

    @Test
    void reception_pasPlusQueCommande() throws Exception {
        CommandeFournisseur commande = commanderFournisseur(stock, 10, 500);
        envoyerReception(commande, 11).andExpect(status().isBadRequest());
    }

    @Test
    void commandeFournisseur_stockDUneAutreBoutiqueRefuse_etSuppressionProtegee() throws Exception {
        Stock autre = stock(produit, b, 5, "500");
        em.flush();
        appel(agentA, post("/api/commandes-fournisseurs"), Map.of("reference", "X", "dateCommande", "2026-01-01 10:00", "total", 10,
                "fournisseur", Map.of("id", 1), "produitsSelectionnes", List.of(Map.of("id_stock", autre.getId(), "quantite", 1, "prix", 10))))
                .andExpect(status().isForbidden());

        CommandeFournisseur commande = commanderFournisseur(stock, 10, 500);
        agentA.setPermissions(new HashSet<>());
        em.flush();
        appel(agentA, delete("/api/commandes-fournisseurs/" + commande.getId()), null).andExpect(status().isForbidden());
    }

    @Test
    void supprimerUneCommandeFournisseurPayee_refuse() throws Exception {
        CommandeFournisseur commande = commanderFournisseur(stock, 10, 500);
        appel(agentA, post("/api/commandes-fournisseurs/" + commande.getId() + "/paiement"), Map.of("montant", 2000)).andExpect(status().isOk());
        appel(agentA, delete("/api/commandes-fournisseurs/" + commande.getId()), null).andExpect(status().isConflict());
    }

    // ---------- outils

    @Test
    void documents_nommentCeluiQuiAFaitLAction_pasCeluiQuiACommande() throws Exception {
        agentA.setNom("Diallo");
        agentA.setPrenom("Vendeur");
        Utilisateur autre = utilisateur("magasinier-a@test.local", a);
        autre.setNom("Keita");
        autre.setPrenom("Magasinier");
        long commande = commanderClient(3);
        CommandeFournisseur achat = commanderFournisseur(stock, 10, 500);

        agentA = em.find(Utilisateur.class, autre.getId());
        payer(commande, 1000).andExpect(status().isOk());
        long livraison = lire(livrer(commande, ligneId(commande), 2).andExpect(status().isOk())).get("id").asLong();
        long reception = recevoir(achat, 10);
        appel(agentA, post("/api/commandes-fournisseurs/" + achat.getId() + "/paiement"), Map.of("montant", 1000, "reference", "P"))
                .andExpect(status().isOk());
        em.flush();
        em.clear();
        long encaisse = em.createQuery("select max(p.id) from PaiementClient p", Long.class).getSingleResult();
        long paye = em.createQuery("select max(p.id) from Paiement p", Long.class).getSingleResult();

        assertThat(texte("receptions/" + reception)).contains("Reçu par : Keita Magasinier").doesNotContain("Diallo");
        assertThat(texte("livraisons/" + livraison)).contains("Livré par : Keita Magasinier").doesNotContain("Diallo");
        assertThat(texte("paiements-clients/" + encaisse)).contains("Encaissé par : Keita Magasinier").doesNotContain("Diallo");
        assertThat(texte("paiements/" + paye)).contains("Enregistré par : Keita Magasinier").doesNotContain("Diallo");
        assertThat(texte("commandes-clients/" + commande)).contains("Établi par : Diallo Vendeur");

        // Documents enregistrés avant cette information : la caisse nomme l'encaisseur, sinon la boutique est affichée.
        em.createNativeQuery("update paiement_client set cree_par = null").executeUpdate();
        em.createNativeQuery("update reception set cree_par = null").executeUpdate();
        em.createNativeQuery("update paiement set cree_par = null").executeUpdate();
        em.clear();
        assertThat(texte("paiements-clients/" + encaisse)).contains("Encaissé par : Keita Magasinier");
        assertThat(texte("receptions/" + reception)).contains("Reçu par : A");
        assertThat(texte("paiements/" + paye)).doesNotContain("Enregistré par");
    }

    @Test
    void codeBarres_uniqueDansLaBoutique_etDonneALEcranDeVente() throws Exception {
        for (String nom : List.of("PRODUIT_CREER", "PRODUIT_MODIFIER", "PRODUIT_LECTURE")) {
            Permission p = permissionRepository.findByName(nom).orElseGet(() -> {
                Permission x = new Permission();
                x.setName(nom);
                return permissionRepository.save(x);
            });
            agentA.getPermissions().add(p);
            agentB.getPermissions().add(p);
        }
        em.flush();
        long lait = lire(creerProduit(agentA, "Lait", " 0123456789012 ").andExpect(status().isOk())).get("id").asLong();
        em.flush();
        em.clear();
        // Même article lu sans le zéro de tête : c'est le même code.
        assertThat(lire(creerProduit(agentA, "Sucre", "123456789012").andExpect(status().isBadRequest())).get("error").asText()).contains("Lait");
        creerProduit(agentB, "Lait", "0123456789012").andExpect(status().isOk());
        creerProduit(agentA, "Savon", "").andExpect(status().isOk());
        creerProduit(agentA, "Bougie", null).andExpect(status().isOk());

        boolean trouve = false;
        for (JsonNode s : lire(appel(agentA, get("/api/stocks"), null))) {
            if (s.get("produit").get("id").asLong() == lait) {
                trouve = true;
                assertThat(s.get("produit").get("codeBarres").asText()).isEqualTo("0123456789012");
            }
        }
        assertThat(trouve).isTrue();

        // Ancienne appli mobile : sans le champ, le code reste ; son propre code n'est pas un doublon ; vide, il s'efface.
        modifierProduit(lait, null).andExpect(status().isOk());
        assertThat(codeDe(lait)).isEqualTo("0123456789012");
        modifierProduit(lait, "0123456789012").andExpect(status().isOk());
        modifierProduit(lait, "").andExpect(status().isOk());
        assertThat(codeDe(lait)).isNull();
    }

    @Autowired private com.smboutique.api.service.ProduitService produitService;

    @Test
    void importExcel_litLesCodesBarres_memeSaisisCommeNombres() throws Exception {
        em.flush();
        produitService.importFromExcel(classeur(new Object[][]{{"Eau", 3274080005003d}, {"Jus", "0012345678905"}, {"Pain", null}}), agentA);
        em.flush();
        em.clear();
        assertThat(produitRepository.findAvecCodeBarres(a.getId()).stream().map(Produit::getCodeBarres))
                .containsExactlyInAnyOrder("3274080005003", "0012345678905");
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> produitService.importFromExcel(
                classeur(new Object[][]{{"Copie", "3274080005003"}}), agentA))
                .isInstanceOfSatisfying(com.smboutique.api.exception.ImportValidationException.class,
                        e -> assertThat(e.getErrors().toString()).contains("Eau"));
    }

    @Autowired private ProduitRepository produitRepository;

    private org.springframework.mock.web.MockMultipartFile classeur(Object[][] lignes) throws Exception {
        try (var wb = new org.apache.poi.xssf.usermodel.XSSFWorkbook(); var out = new java.io.ByteArrayOutputStream()) {
            var f = wb.createSheet();
            var entete = f.createRow(0);
            entete.createCell(0).setCellValue("nomProduit");
            entete.createCell(1).setCellValue("codeBarres");
            for (int i = 0; i < lignes.length; i++) {
                var l = f.createRow(i + 1);
                l.createCell(0).setCellValue((String) lignes[i][0]);
                if (lignes[i][1] instanceof Double d) l.createCell(1).setCellValue(d);
                else if (lignes[i][1] != null) l.createCell(1).setCellValue((String) lignes[i][1]);
            }
            wb.write(out);
            return new org.springframework.mock.web.MockMultipartFile("file", "p.xlsx", null, out.toByteArray());
        }
    }

    private String codeDe(long id) {
        em.flush();
        em.clear();
        return em.find(Produit.class, id).getCodeBarres();
    }

    private ResultActions creerProduit(Utilisateur qui, String nom, String code) throws Exception {
        return appel(qui, champs(post("/api/produits"), nom, code), null);
    }

    private ResultActions modifierProduit(long id, String code) throws Exception {
        return appel(agentA, champs(put("/api/produits/" + id), "Lait", code), null);
    }

    private MockHttpServletRequestBuilder champs(MockHttpServletRequestBuilder r, String nom, String code) {
        r.param("nomProduit", nom).param("productImage", "").param("prixEnGros", "").param("prixDetail", "").param("prixAchat", "500")
                .param("alerteStock", "").param("quantiteInitiale", "5");
        return code == null ? r : r.param("codeBarres", code);
    }

    private String texte(String document) throws Exception {
        byte[] pdf = appel(agentA, get("/api/" + document + "/pdf"), null).andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray();
        try (var doc = org.apache.pdfbox.pdmodel.PDDocument.load(pdf)) {
            return new org.apache.pdfbox.text.PDFTextStripper().getText(doc).replaceAll("\\s+", " ");
        }
    }

    private long vendre(int quantite, int remise) throws Exception {
        int total = quantite * 1000;
        return lire(appel(agentA, post("/api/ventes/cash"), Map.of("reference", "V-" + System.nanoTime(), "total", total, "remise", remise,
                "montantRecu", total - remise, "monnaieRembourse", 0, "produitsSelectionnes", List.of(Map.of("id_stock", stock.getId(),
                        "quantite", quantite, "venteParConditionnement", false, "prix", 1000, "priceMode", "DETAIL"))))
                .andExpect(status().isOk())).get("id").asLong();
    }

    private long commanderClient(int quantite) throws Exception {
        appel(agentA, post("/api/ventes/full"), Map.of("reference", "CC-" + System.nanoTime(), "total", quantite * 1000,
                "produitsSelectionnes", List.of(Map.of("id_stock", stock.getId(), "quantite", quantite, "prix", 1000, "priceMode", "DETAIL"))))
                .andExpect(status().isOk());
        em.flush();
        em.clear();
        recharger();
        return em.createQuery("select max(c.id) from CommandeClient c", Long.class).getSingleResult();
    }

    private long ligneId(long commande) {
        return em.createQuery("select l.id from LigneCommandeClient l where l.commandeClient.id = :c", Long.class)
                .setParameter("c", commande).getSingleResult();
    }

    private ResultActions payer(long commande, int montant) throws Exception {
        return appel(agentA, post("/api/commandes-clients/" + commande + "/paiement"), Map.of("montant", montant, "referenceCaisse", "C-A"));
    }

    private ResultActions livrer(long commande, long ligne, int quantite) throws Exception {
        return appel(agentA, post("/api/commandes-clients/" + commande + "/livraisons"), Map.of("reference", "L",
                "lignes", List.of(Map.of("ligneCommandeId", ligne, "stockId", stock.getId(), "quantite", quantite))));
    }

    private CommandeFournisseur commanderFournisseur(Stock s, int quantite, int prix) {
        Fournisseur f = new Fournisseur();
        f.setNom("F");
        em.persist(f);
        CommandeFournisseur c = new CommandeFournisseur();
        c.setReference("CF");
        c.setBoutique(a);
        c.setFournisseur(f);
        c.setTotal(quantite * prix);
        c.setDateCommande(LocalDateTime.now());
        em.persist(c);
        LigneCommande l = new LigneCommande();
        l.setCommandeFournisseur(c);
        l.setStock(s);
        l.setQuantite(quantite);
        l.setQuantiteLivre(0);
        l.setNewPrice(prix);
        em.persist(l);
        em.flush();
        em.clear();
        recharger();
        return c;
    }

    private ResultActions envoyerReception(CommandeFournisseur commande, int quantite) throws Exception {
        return appel(agentA, post("/api/receptions/create"), Map.of("idCommandeFournisseur", commande.getId(), "reference", "R",
                "lignesReception", List.of(Map.of("idProduit", produit.getId(), "receptionActuelle", quantite))));
    }

    private long recevoir(CommandeFournisseur commande, int quantite) throws Exception {
        return lire(envoyerReception(commande, quantite).andExpect(status().isOk())).get("id").asLong();
    }

    private ResultActions appel(Utilisateur qui, MockHttpServletRequestBuilder requete, Object corps) throws Exception {
        if (corps != null) requete.contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(corps));
        return mockMvc.perform(requete.with(user(qui.getEmail())));
    }

    private JsonNode lire(ResultActions r) throws Exception {
        return json.readTree(r.andReturn().getResponse().getContentAsString());
    }

    private void recharger() {
        agentA = em.find(Utilisateur.class, agentA.getId());
        produit = em.find(Produit.class, produit.getId());
        stock = em.find(Stock.class, stock.getId());
        caisse = em.find(Caisse.class, caisse.getId());
        a = em.find(Boutique.class, a.getId());
        b = em.find(Boutique.class, b.getId());
    }

    private Stock stockActuel() {
        return em.find(Stock.class, stock.getId());
    }

    private int quantite() {
        return stockActuel().getQuantiteDisponible();
    }

    private int solde() {
        return em.find(Caisse.class, caisse.getId()).getMontantTotal();
    }

    private Boutique boutique(String nom) {
        Boutique x = new Boutique();
        x.setNom(nom);
        em.persist(x);
        return x;
    }

    private Stock stock(Produit p, Boutique x, int quantite, String cout) {
        Stock s = new Stock();
        s.setProduit(p);
        s.setBoutique(x);
        s.setQuantiteDisponible(quantite);
        s.setCostAverage(new BigDecimal(cout));
        em.persist(s);
        return s;
    }

    private Caisse caisse(Boutique x, String reference, int montant) {
        Caisse c = new Caisse();
        c.setBoutique(x);
        c.setReference(reference);
        c.setStatut("OUVERTE");
        c.setMontantTotal(montant);
        em.persist(c);
        return c;
    }

    private Utilisateur utilisateur(String email, Boutique x) {
        Set<Permission> permissions = new HashSet<>();
        for (String nom : PERMISSIONS) {
            permissions.add(permissionRepository.findByName(nom).orElseGet(() -> {
                Permission p = new Permission();
                p.setName(nom);
                return permissionRepository.save(p);
            }));
        }
        Utilisateur u = new Utilisateur();
        u.setEmail(email);
        u.setBoutique(x);
        u.setPermissions(permissions);
        em.persist(u);
        return u;
    }
}
