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

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Un superadmin n'a pas de boutique : il agit dans celle qu'il a choisie en haut de l'écran. */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class SuperadminBoutiqueTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper json;
    @Autowired private EntityManager em;
    @Autowired private RoleRepository roleRepository;
    @Autowired private PermissionRepository permissionRepository;

    private Boutique a;
    private Boutique b;
    private Utilisateur superadmin;
    private Utilisateur vendeur;

    @BeforeEach
    void setUp() {
        a = boutique("A");
        b = boutique("B");
        Role role = roleRepository.findByName("SUPERADMIN").orElseGet(() -> {
            Role r = new Role();
            r.setName("SUPERADMIN");
            return roleRepository.save(r);
        });
        superadmin = utilisateur("super@test.local", a, "PRODUIT_CREER", "PRODUIT_LECTURE", "INVENTAIRE_LECTURE", "INVENTAIRE_CREER",
                "UTILISATEUR_LECTURE", "PAIEMENT_CREER");
        superadmin.setRoles(new HashSet<>(Set.of(role))); // rattaché à A en base, comme en production
        vendeur = utilisateur("vendeur@test.local", a, "VENTE_CREER", "PRODUIT_CREER");
        stock("Riz", a);
        stock("Sucre", b);
        em.flush();
    }

    @Test
    void produitCree_vaDansLaBoutiqueChoisie() throws Exception {
        long id = lire(appel(superadmin, b, creerProduit("Savon")).andExpect(status().isOk())).get("id").asLong();
        assertThat(boutiquesDuProduit(id)).containsExactly(b.getId());
    }

    @Test
    void sansBoutiqueChoisie_creationRefuseeClairement() throws Exception {
        JsonNode r = lire(appel(superadmin, null, creerProduit("Savon")).andExpect(status().isBadRequest()));
        assertThat(r.get("error").asText()).contains("Choisissez d'abord une boutique");
        appel(superadmin, null, corps(post("/api/ventes/cash"), Map.of())).andExpect(status().isBadRequest());
        appel(superadmin, null, corps(post("/api/unites"), Map.of("libelle", "Carton"))).andExpect(status().isBadRequest());
        appel(superadmin, null, corps(post("/api/magasins"), Map.of("nom", "M"))).andExpect(status().isBadRequest());
    }

    @Test
    void uniteEtMagasin_dansLaBoutiqueChoisie_saufSiUneAutreEstIndiquee() throws Exception {
        assertThat(lire(appel(superadmin, b, corps(post("/api/unites"), Map.of("libelle", "Carton")))).at("/boutique/id").asLong()).isEqualTo(b.getId());
        assertThat(lire(appel(superadmin, b, corps(post("/api/magasins"), Map.of("nom", "M")))).at("/boutique/id").asLong()).isEqualTo(b.getId());
        assertThat(lire(appel(superadmin, b, corps(post("/api/unites"), Map.of("libelle", "Sac", "boutique", Map.of("id", a.getId())))))
                .at("/boutique/id").asLong()).isEqualTo(a.getId());
    }

    @Test
    void listes_limiteesALaBoutiqueChoisie() throws Exception {
        assertThat(noms(lire(appel(superadmin, b, get("/api/stocks"))))).containsExactly("Sucre");
        assertThat(noms(lire(appel(superadmin, b, get("/api/stocks?level=boutique"))))).containsExactly("Sucre");
        assertThat(noms(lire(appel(superadmin, null, get("/api/stocks"))))).contains("Riz", "Sucre");
        assertThat(lire(appel(superadmin, b, get("/api/produits")))).hasSize(1);
    }

    @Test
    void autreUtilisateur_neSortPasDeSaBoutique() throws Exception {
        assertThat(noms(lire(appel(vendeur, b, get("/api/stocks"))))).containsExactly("Riz");
        long id = lire(appel(vendeur, b, creerProduit("Savon")).andExpect(status().isOk())).get("id").asLong();
        assertThat(boutiquesDuProduit(id)).containsExactly(a.getId());
    }

    @Test
    void elementExistant_resteDansSaBoutique() throws Exception {
        CommandeFournisseur c = new CommandeFournisseur();
        c.setBoutique(a);
        c.setTotal(1000);
        c.setPaie(0);
        em.persist(c);
        em.flush();
        // B est affichée, mais la commande appartient à A : le paiement doit la trouver.
        int s = appel(superadmin, b, corps(post("/api/commandes-fournisseurs/" + c.getId() + "/paiement"), Map.of("montant", 100)))
                .andReturn().getResponse().getStatus();
        assertThat(s).isNotIn(403, 404);
    }

    @Test
    void superadmin_afficheSansBoutique_etRienNEstModifieEnBase() throws Exception {
        for (JsonNode u : lire(appel(superadmin, b, get("/api/users")))) {
            if (u.get("id").asLong() == superadmin.getId()) assertThat(u.get("boutique").isNull()).isTrue();
        }
        assertThat(lire(appel(superadmin, null, get("/api/auth/me"))).path("currentBoutique").isMissingNode()
                || lire(appel(superadmin, null, get("/api/auth/me"))).path("currentBoutique").isNull()).isTrue();
        em.flush();
        em.clear();
        assertThat(em.createQuery("select u.boutique.id from Utilisateur u where u.id = :id", Long.class)
                .setParameter("id", superadmin.getId()).getSingleResult()).isEqualTo(a.getId());
    }

    private MockHttpServletRequestBuilder creerProduit(String nom) {
        return post("/api/produits").param("nomProduit", nom).param("productImage", "").param("prixAchat", "100")
                .param("prixEnGros", "120").param("prixDetail", "150").param("alerteStock", "1").param("quantiteInitiale", "5");
    }

    private MockHttpServletRequestBuilder corps(MockHttpServletRequestBuilder r, Object o) throws Exception {
        return r.contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(o));
    }

    private ResultActions appel(Utilisateur u, Boutique choisie, MockHttpServletRequestBuilder r) throws Exception {
        em.flush();
        em.clear();
        boolean superAdmin = u == superadmin;
        if (choisie != null) r.header("X-Boutique-Id", choisie.getId());
        return mockMvc.perform(r.with(user(u.getEmail()).roles(superAdmin ? "SUPERADMIN" : "VENDEUR")));
    }

    private JsonNode lire(ResultActions r) throws Exception {
        return json.readTree(r.andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8));
    }

    private List<String> noms(JsonNode stocks) {
        return stocks.findValues("nomProduit").stream().map(JsonNode::asText).distinct().toList();
    }

    private List<Long> boutiquesDuProduit(long id) {
        return em.createQuery("select s.boutique.id from Stock s where s.produit.id = :id", Long.class).setParameter("id", id).getResultList();
    }

    private Boutique boutique(String nom) {
        Boutique x = new Boutique();
        x.setNom(nom);
        em.persist(x);
        return x;
    }

    private void stock(String nom, Boutique boutique) {
        Produit p = new Produit();
        p.setNomProduit(nom);
        em.persist(p);
        Stock s = new Stock();
        s.setProduit(p);
        s.setBoutique(boutique);
        s.setQuantiteDisponible(10);
        em.persist(s);
    }

    private Utilisateur utilisateur(String email, Boutique boutique, String... permissions) {
        Utilisateur u = new Utilisateur();
        u.setEmail(email);
        u.setNom(email);
        u.setStatut("on");
        u.setBoutique(boutique);
        Set<Permission> perms = new HashSet<>();
        for (String n : permissions) {
            perms.add(permissionRepository.findByName(n).orElseGet(() -> {
                Permission p = new Permission();
                p.setName(n);
                return permissionRepository.save(p);
            }));
        }
        u.setPermissions(perms);
        em.persist(u);
        return u;
    }
}
