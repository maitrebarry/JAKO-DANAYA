package com.smboutique.api.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.smboutique.api.model.*;
import com.smboutique.api.repository.*;
import com.smboutique.api.security.UserDetailsServiceImpl;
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

import java.util.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Un administrateur ne voit et ne donne que les permissions qu'il possède lui-même. */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class DelegationPermissionsTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper json;
    @Autowired private EntityManager em;
    @Autowired private RoleRepository roleRepository;
    @Autowired private PermissionRepository permissionRepository;
    @Autowired private UserDetailsServiceImpl userDetailsService;

    private Boutique a;
    private Utilisateur superadmin, admin, gerant;

    @BeforeEach
    void setUp() {
        a = new Boutique();
        a.setNom("A");
        em.persist(a);
        Boutique b = new Boutique();
        b.setNom("B");
        em.persist(b);
        permission("RAPPORT_CREER");
        permission("BOUTIQUE_CREER");
        superadmin = utilisateur("sa@test.local", "SUPERADMIN", role("SUPERADMIN"));
        admin = utilisateur("ad@test.local", "ADMIN", role("ADMIN"), "UTILISATEUR_GERER", "VENTE_CREER", "PRODUIT_LECTURE");
        gerant = utilisateur("ge@test.local", "GERANT_BOUTIQUE", role("MANAGER"), "BOUTIQUE_CREER");
        em.flush();
    }

    @Test
    void admin_ouvreConfiguration_etNeVoitQueSaBoutique() throws Exception {
        JsonNode r = lire(appel(admin, get("/api/boutiques")).andExpect(status().isOk()));
        assertThat(r).hasSize(1);
        assertThat(r.get(0).get("nom").asText()).isEqualTo("A");
        JsonNode users = lire(appel(admin, get("/api/users")).andExpect(status().isOk()));
        assertThat(users.findValuesAsText("email")).contains("ge@test.local").doesNotContain("sa@test.local");
    }

    @Test
    void admin_neModifiePasLeSuperadmin() throws Exception {
        appel(admin, corps(put("/api/users/" + superadmin.getId()), Map.of("nom", "X", "email", "sa@test.local", "motDePasse", "Abcdef1!")))
                .andExpect(status().isForbidden());
        appel(admin, corps(patch("/api/users/" + superadmin.getId() + "/statut"), Map.of("statut", "off"))).andExpect(status().isForbidden());
    }

    @Test
    void admin_neVoitQueSesPermissions() throws Exception {
        Set<String> vues = noms(lire(appel(admin, get("/api/admin/permissions")).andExpect(status().isOk())));
        assertThat(vues).contains("UTILISATEUR_GERER", "VENTE_CREER", "PRODUIT_LECTURE").doesNotContain("BOUTIQUE_CREER");
        assertThat(noms(lire(appel(superadmin, get("/api/admin/permissions"))))).contains("BOUTIQUE_CREER", "RAPPORT_CREER");
    }

    @Test
    void admin_neDonneQueCeQuIlPossede_etNeRetirePasLeReste() throws Exception {
        appel(admin, corps(post("/api/admin/utilisateurs/" + gerant.getId() + "/permissions"),
                List.of(permission("VENTE_CREER").getId(), permission("INCONNUE_DE_L_ADMIN").getId()))).andExpect(status().isOk());
        assertThat(directes(gerant)).containsExactlyInAnyOrder("VENTE_CREER", "BOUTIQUE_CREER");
        // Il peut aussi reprendre ce qu'il a donné.
        appel(admin, corps(post("/api/admin/utilisateurs/" + gerant.getId() + "/permissions"), List.of())).andExpect(status().isOk());
        assertThat(directes(gerant)).containsExactly("BOUTIQUE_CREER");
    }

    @Test
    void modifierUnUtilisateur_neTouchePasSesPermissions() throws Exception {
        for (Utilisateur qui : List.of(superadmin, admin)) {
            appel(qui, corps(put("/api/users/" + gerant.getId()), Map.of("nom", "Nouveau", "email", gerant.getEmail(), "statut", "on",
                    "typeUtilisateur", "GERANT_BOUTIQUE", "boutique", Map.of("id", a.getId()), "permissions", List.of()))).andExpect(status().isOk());
            assertThat(directes(gerant)).containsExactly("BOUTIQUE_CREER");
        }
    }

    @Test
    void admin_neNommePasUnAutreAdmin_niNeDonneDePermissionALaCreation() throws Exception {
        appel(admin, corps(post("/api/users"), Map.of("nom", "X", "email", "x@test.local", "motDePasse", "Abcdef1!",
                "typeUtilisateur", "ADMINISTRATEUR"))).andExpect(status().isForbidden());
        JsonNode cree = lire(appel(admin, corps(post("/api/users"), Map.of("nom", "Y", "email", "y@test.local", "motDePasse", "Abcdef1!",
                "typeUtilisateur", "GERANT_BOUTIQUE", "permissions",
                List.of(Map.of("id", permission("VENTE_CREER").getId()), Map.of("id", permission("BOUTIQUE_CREER").getId()))))).andExpect(status().isOk()));
        assertThat(directes(em.find(Utilisateur.class, cree.get("id").asLong()))).containsExactly("VENTE_CREER");
    }

    @Test
    void adminCreeParLeSuperadmin_aToutSaufLesReservees() throws Exception {
        JsonNode cree = lire(appel(superadmin, corps(post("/api/users"), Map.of("nom", "Z", "email", "z@test.local", "motDePasse", "Abcdef1!",
                "typeUtilisateur", "ADMINISTRATEUR", "boutique", Map.of("id", a.getId())))).andExpect(status().isOk()));
        assertThat(directes(em.find(Utilisateur.class, cree.get("id").asLong()))).contains("RAPPORT_CREER", "VENTE_CREER").doesNotContain("BOUTIQUE_CREER");
    }

    private ResultActions appel(Utilisateur u, MockHttpServletRequestBuilder r) throws Exception {
        em.flush();
        em.clear();
        return mockMvc.perform(r.with(user(userDetailsService.loadUserByUsername(u.getEmail()))));
    }

    private MockHttpServletRequestBuilder corps(MockHttpServletRequestBuilder r, Object o) throws Exception {
        return r.contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(o));
    }

    private JsonNode lire(ResultActions r) throws Exception {
        return json.readTree(r.andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8));
    }

    private Set<String> noms(JsonNode permissions) {
        return new HashSet<>(permissions.findValuesAsText("name"));
    }

    private List<String> directes(Utilisateur u) {
        em.flush();
        em.clear();
        return em.find(Utilisateur.class, u.getId()).getPermissions().stream().map(Permission::getName).toList();
    }

    private Permission permission(String nom) {
        return permissionRepository.findByName(nom).orElseGet(() -> {
            Permission p = new Permission();
            p.setName(nom);
            return permissionRepository.save(p);
        });
    }

    private Role role(String nom) {
        return roleRepository.findByName(nom).orElseGet(() -> {
            Role r = new Role();
            r.setName(nom);
            return roleRepository.save(r);
        });
    }

    private Utilisateur utilisateur(String email, String type, Role role, String... permissions) {
        Utilisateur u = new Utilisateur();
        u.setEmail(email);
        u.setNom(email);
        u.setStatut("on");
        u.setTypeUtilisateur(type);
        u.setBoutique(a);
        u.setRoles(new HashSet<>(Set.of(role)));
        Set<Permission> perms = new HashSet<>();
        for (String n : permissions) perms.add(permission(n));
        u.setPermissions(perms);
        em.persist(u);
        return u;
    }
}
