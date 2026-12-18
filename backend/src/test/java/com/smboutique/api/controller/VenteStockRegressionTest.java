package com.smboutique.api.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.smboutique.api.model.*;
import com.smboutique.api.repository.*;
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
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Remises en caisse, cloisonnement entre boutiques et choix du stock pour les pertes. */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class VenteStockRegressionTest {

    private static final int PRIX = 1000;

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private BoutiqueRepository boutiqueRepository;
    @Autowired private MagasinRepository magasinRepository;
    @Autowired private ProduitRepository produitRepository;
    @Autowired private StockRepository stockRepository;
    @Autowired private UtilisateurRepository utilisateurRepository;
    @Autowired private PermissionRepository permissionRepository;
    @Autowired private CaisseRepository caisseRepository;

    private Boutique boutiqueA;
    private Boutique boutiqueB;
    private Produit produit;
    private Caisse caisse;
    private Utilisateur vendeurA;

    @BeforeEach
    void setUp() {
        boutiqueA = boutique("A");
        boutiqueB = boutique("B");

        produit = new Produit();
        produit.setNomProduit("Produit");
        produit.setPrixAchat(PRIX);
        produit = produitRepository.save(produit);

        Set<Permission> permissions = new HashSet<>();
        for (String name : List.of("VENTE_CREER", "TRANSFERT_CREER", "UTILISA_PERTE_CREER", "UTILISA_PERTE_MODIFIER")) {
            permissions.add(permissionRepository.findByName(name).orElseGet(() -> {
                Permission p = new Permission();
                p.setName(name);
                return permissionRepository.save(p);
            }));
        }
        vendeurA = new Utilisateur();
        vendeurA.setEmail("vendeur-a@test.local");
        vendeurA.setBoutique(boutiqueA);
        vendeurA.setPermissions(permissions);
        vendeurA = utilisateurRepository.save(vendeurA);

        caisse = new Caisse();
        caisse.setBoutique(boutiqueA);
        caisse.setReference("CAISSE-A");
        caisse.setStatut("on");
        caisse.setMontantTotal(0);
        caisse = caisseRepository.saveAndFlush(caisse);
    }

    @Test
    void remise_totalBrutEnvoyeParLeWeb_caisseRecoitLeNet() throws Exception {
        Stock stock = stock(boutiqueA, null);
        vendre(stock, 2000, 500).andExpect(status().isOk())
                .andExpect(jsonPath("$.montantTotal").value(2000))
                .andExpect(jsonPath("$.netAPayer").value(1500));
        assertThat(quantite(stock)).isEqualTo(8);
        assertThat(soldeCaisse()).isEqualTo(1500);
    }

    @Test
    void remise_totalNetEnvoyeParLeMobile_memeResultatQueLeWeb() throws Exception {
        Stock stock = stock(boutiqueA, null);
        vendre(stock, 1500, 500).andExpect(status().isOk())
                .andExpect(jsonPath("$.montantTotal").value(2000))
                .andExpect(jsonPath("$.netAPayer").value(1500));
        assertThat(quantite(stock)).isEqualTo(8);
        assertThat(soldeCaisse()).isEqualTo(1500);
    }

    @Test
    void totalOuRemiseIncoherents_refuses() throws Exception {
        Stock stock = stock(boutiqueA, null);
        vendre(stock, 1700, 500).andExpect(status().isBadRequest());
        vendre(stock, 2000, 2001).andExpect(status().isBadRequest());
        vendre(stock, 2000, -100).andExpect(status().isBadRequest());
        assertThat(quantite(stock)).isEqualTo(10);
        assertThat(soldeCaisse()).isZero();
    }

    @Test
    void venteDuStockDUneAutreBoutique_refusee() throws Exception {
        Stock stockB = stock(boutiqueB, null);
        vendre(stockB, 2000, 0).andExpect(status().isForbidden());
        assertThat(quantite(stockB)).isEqualTo(10);
        assertThat(soldeCaisse()).isZero();

        commander(stockB).andExpect(status().isForbidden());
        commander(stock(boutiqueA, null)).andExpect(status().isOk());
    }

    @Test
    void transfertParStock_limiteASaBoutique() throws Exception {
        Stock magasinA = stock(boutiqueA, magasin(boutiqueA));
        Stock stockA = stock(boutiqueA, null);
        Stock magasinB = stock(boutiqueB, magasin(boutiqueB));
        Stock stockB = stock(boutiqueB, null);

        transferer(magasinB, stockA).andExpect(status().isForbidden());
        transferer(magasinA, stockB).andExpect(status().isForbidden());
        assertThat(quantite(magasinB)).isEqualTo(10);
        assertThat(quantite(magasinA)).isEqualTo(10);

        transferer(magasinA, stockA).andExpect(status().isOk());
        assertThat(quantite(magasinA)).isEqualTo(6);
        assertThat(quantite(stockA)).isEqualTo(14);
    }

    @Test
    void transfertParEmplacement_limiteASaBoutique() throws Exception {
        Magasin magA = magasin(boutiqueA);
        Magasin magB = magasin(boutiqueB);
        Stock stockMagA = stock(boutiqueA, magA);
        Stock stockMagB = stock(boutiqueB, magB);
        Stock stockA = stock(boutiqueA, null);

        transfererEmplacement("MAGASIN", magB.getId(), "BOUTIQUE", boutiqueA.getId()).andExpect(status().isForbidden());
        transfererEmplacement("MAGASIN", magA.getId(), "BOUTIQUE", boutiqueB.getId()).andExpect(status().isForbidden());
        assertThat(quantite(stockMagB)).isEqualTo(10);

        transfererEmplacement("MAGASIN", magA.getId(), "BOUTIQUE", boutiqueA.getId()).andExpect(status().isOk());
        assertThat(quantite(stockMagA)).isEqualTo(6);
        transfererEmplacement("BOUTIQUE", boutiqueA.getId(), "MAGASIN", magA.getId()).andExpect(status().isOk());
        assertThat(quantite(stockMagA)).isEqualTo(10);
        assertThat(quantite(stockA)).isEqualTo(10);
    }

    @Test
    void perteSansMagasin_decrementeLeStockBoutique() throws Exception {
        // magasin stock created first: it used to be picked because it came first
        Stock stockMagasin = stock(boutiqueA, magasin(boutiqueA));
        Stock stockBoutique = stock(boutiqueA, null);

        envoyer(post("/api/mouvements/utilisations"), Map.of("produitId", produit.getId(), "quantite", 3, "sousType", "PERTE"))
                .andExpect(status().isOk());
        envoyer(post("/api/utilisation-pertes"), Map.of("produit", Map.of("id", produit.getId()), "quantite", 2, "type", "PERTE"))
                .andExpect(status().isOk());

        assertThat(quantite(stockMagasin)).isEqualTo(10);
        assertThat(quantite(stockBoutique)).isEqualTo(5);
    }

    @Test
    void modificationDUnePerteMagasin_resteSurLeMagasin() throws Exception {
        Magasin mag = magasin(boutiqueA);
        Stock stockBoutique = stock(boutiqueA, null);
        Stock stockMagasin = stock(boutiqueA, mag);

        String json = envoyer(post("/api/utilisation-pertes"), Map.of("produit", Map.of("id", produit.getId()),
                "magasin", Map.of("id", mag.getId()), "quantite", 3, "type", "PERTE"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(quantite(stockMagasin)).isEqualTo(7);

        long id = objectMapper.readTree(json).get("id").asLong();
        envoyer(put("/api/utilisation-pertes/" + id), Map.of("produit", Map.of("id", produit.getId()), "quantite", 5, "type", "PERTE"))
                .andExpect(status().isOk());

        assertThat(quantite(stockMagasin)).isEqualTo(5);
        assertThat(quantite(stockBoutique)).isEqualTo(10);
    }

    private ResultActions vendre(Stock stock, int total, int remise) throws Exception {
        return envoyer(post("/api/ventes/cash"), Map.of("total", total, "remise", remise, "montantRecu", 2000, "monnaieRembourse", 0,
                "produitsSelectionnes", List.of(Map.of("id_stock", stock.getId(), "quantite", 2,
                        "venteParConditionnement", false, "prix", PRIX, "priceMode", "DETAIL"))));
    }

    private ResultActions commander(Stock stock) throws Exception {
        return envoyer(post("/api/ventes/full"), Map.of("reference", "CMD", "total", 2000, "produitsSelectionnes",
                List.of(Map.of("id_stock", stock.getId(), "quantite", 2, "prix", PRIX, "priceMode", "DETAIL"))));
    }

    private ResultActions transferer(Stock source, Stock destination) throws Exception {
        return envoyer(post("/api/transferts"), Map.of("sourceStockId", source.getId(), "destStockId", destination.getId(), "quantite", 4));
    }

    private ResultActions transfererEmplacement(String sourceType, Long sourceId, String destType, Long destId) throws Exception {
        return envoyer(post("/api/transferts/locations"), Map.of("sourceType", sourceType, "sourceId", sourceId,
                "destType", destType, "destId", destId, "items", List.of(Map.of("produitId", produit.getId(), "quantite", 4))));
    }

    private ResultActions envoyer(MockHttpServletRequestBuilder request, Object body) throws Exception {
        return mockMvc.perform(request.contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(body)).with(user(vendeurA.getEmail())));
    }

    private Boutique boutique(String nom) {
        Boutique b = new Boutique();
        b.setNom(nom);
        return boutiqueRepository.save(b);
    }

    private Magasin magasin(Boutique boutique) {
        Magasin m = new Magasin();
        m.setNom("Magasin " + boutique.getNom());
        m.setBoutique(boutique);
        return magasinRepository.save(m);
    }

    private Stock stock(Boutique boutique, Magasin magasin) {
        Stock s = new Stock();
        s.setProduit(produit);
        s.setBoutique(boutique);
        s.setMagasin(magasin);
        s.setQuantiteDisponible(10);
        s.setCostAverage(BigDecimal.valueOf(PRIX));
        return stockRepository.saveAndFlush(s);
    }

    private int quantite(Stock stock) {
        return stockRepository.findById(stock.getId()).orElseThrow().getQuantiteDisponible();
    }

    private int soldeCaisse() {
        return caisseRepository.findById(caisse.getId()).orElseThrow().getMontantTotal();
    }
}
