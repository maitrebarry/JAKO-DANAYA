package com.smboutique.api.controller;

import com.smboutique.api.model.Boutique;
import com.smboutique.api.model.Role;
import com.smboutique.api.model.Utilisateur;
import com.smboutique.api.repository.RoleRepository;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashSet;
import java.util.Set;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Le superadmin change le numéro de paiement ; les boutiques voient le nouveau numéro. */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class NumerosPaiementControllerTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private EntityManager em;
    @Autowired private RoleRepository roles;

    @BeforeEach
    void setUp() {
        Boutique b = new Boutique();
        b.setNom("B");
        em.persist(b);
        utilisateur("proprio-numeros@test.local", b, "PROPRIETAIRE");
        utilisateur("super-numeros@test.local", null, "SUPERADMIN");
    }

    @Test
    void superadminChangeLeNumero_etLaBoutiqueLeVoit() throws Exception {
        mockMvc.perform(put("/api/admin/subscriptions/payment-numbers")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"ORANGE_MONEY\":\"70 00 00 01\",\"WAVE\":\"70000002\",\"MOBICASH\":\"60000003\"}")
                        .with(user("super-numeros@test.local").roles("SUPERADMIN")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ORANGE_MONEY").value("70000001"));

        mockMvc.perform(get("/api/subscription/payment-numbers").with(user("proprio-numeros@test.local").roles("PROPRIETAIRE")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ORANGE_MONEY").value("70000001"))
                .andExpect(jsonPath("$.WAVE").value("70000002"))
                .andExpect(jsonPath("$.MOBICASH").value("60000003"));
    }

    @Test
    void unProprietaireNePeutPasChangerLeNumero() throws Exception {
        mockMvc.perform(put("/api/admin/subscriptions/payment-numbers")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"ORANGE_MONEY\":\"70000001\"}")
                        .with(user("proprio-numeros@test.local").roles("PROPRIETAIRE")))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/subscription/payment-numbers").with(user("proprio-numeros@test.local").roles("PROPRIETAIRE")))
                .andExpect(jsonPath("$.ORANGE_MONEY").value("74745669"));
    }

    @Test
    void numeroInvalideRefuse() throws Exception {
        mockMvc.perform(put("/api/admin/subscriptions/payment-numbers")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"ORANGE_MONEY\":\"70000001\",\"WAVE\":\"abc\"}")
                        .with(user("super-numeros@test.local").roles("SUPERADMIN")))
                .andExpect(status().isBadRequest());
        // rien n'a changé, même pas le numéro Orange Money qui était valide
        mockMvc.perform(get("/api/subscription/payment-numbers").with(user("proprio-numeros@test.local").roles("PROPRIETAIRE")))
                .andExpect(jsonPath("$.ORANGE_MONEY").value("74745669"))
                .andExpect(jsonPath("$.WAVE").value("74745669"));
    }

    @Test
    void unSeulCanalChange_lesAutresGardentLeurNumero() throws Exception {
        mockMvc.perform(put("/api/admin/subscriptions/payment-numbers")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"WAVE\":\"+223 70 00 00 09\"}")
                        .with(user("super-numeros@test.local").roles("SUPERADMIN")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.WAVE").value("+22370000009"))
                .andExpect(jsonPath("$.ORANGE_MONEY").value("74745669"))
                .andExpect(jsonPath("$.MTN").value("67205736"));
    }

    @Test
    void lAncienNumeroResteConnu_apresUnChangement() throws Exception {
        mockMvc.perform(put("/api/admin/subscriptions/payment-numbers")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"MOBICASH\":\"60000099\"}")
                        .with(user("super-numeros@test.local").roles("SUPERADMIN")))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/admin/subscriptions/payment-numbers/history").with(user("super-numeros@test.local").roles("SUPERADMIN")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.numero == '67205736')].canal").value(org.hamcrest.Matchers.hasItem("MOBICASH")))
                .andExpect(jsonPath("$[?(@.numero == '60000099')]").isEmpty());
        // Un numéro encore utilisé par un autre canal (Orange et Wave partagent le même) n'est pas « ancien ».
        mockMvc.perform(put("/api/admin/subscriptions/payment-numbers")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"ORANGE_MONEY\":\"70000011\"}")
                        .with(user("super-numeros@test.local").roles("SUPERADMIN")))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/admin/subscriptions/payment-numbers/history").with(user("super-numeros@test.local").roles("SUPERADMIN")))
                .andExpect(jsonPath("$[?(@.numero == '74745669')]").isEmpty());
        mockMvc.perform(get("/api/admin/subscriptions/payment-numbers/history").with(user("proprio-numeros@test.local").roles("PROPRIETAIRE")))
                .andExpect(status().isForbidden());
    }

    private void utilisateur(String email, Boutique boutique, String role) {
        Utilisateur u = new Utilisateur();
        u.setEmail(email);
        u.setNom(email);
        u.setStatut("on");
        u.setBoutique(boutique);
        Role r = roles.findByName(role).orElseGet(() -> {
            Role n = new Role();
            n.setName(role);
            return roles.save(n);
        });
        u.setRoles(new HashSet<>(Set.of(r)));
        em.persist(u);
        em.flush();
    }
}
