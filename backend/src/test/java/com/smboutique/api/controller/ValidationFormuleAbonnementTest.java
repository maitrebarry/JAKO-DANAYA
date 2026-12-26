package com.smboutique.api.controller;

import com.smboutique.api.model.Boutique;
import com.smboutique.api.model.Role;
import com.smboutique.api.model.Utilisateur;
import com.smboutique.api.repository.RoleRepository;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Le superadmin valide un paiement d'abonnement en choisissant la formule réellement payée.
 * Le code des abonnements utilise « INSERT … RETURNING », que H2 ne connaît pas : ce test ne tourne
 * que sur une vraie base Postgres, donnée par SPRING_DATASOURCE_URL.
 */
@EnabledIfEnvironmentVariable(named = "SPRING_DATASOURCE_URL", matches = "jdbc:postgresql:.*")
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class ValidationFormuleAbonnementTest {

    private static final String SUPER = "super-formule@test.local";

    @Autowired private MockMvc mockMvc;
    @Autowired private EntityManager em;
    @Autowired private RoleRepository roles;
    @Autowired private JdbcTemplate jdbc;

    private long paiementId;
    private long boutiqueId;

    @BeforeEach
    void setUp() {
        Boutique b = new Boutique();
        b.setNom("Boutique formule");
        em.persist(b);
        boutiqueId = b.getId();
        superadmin();

        long mensuel = plan("ESSAI_1M", "Essai mensuel", 1, 5000);
        plan("ESSAI_3M", "Essai trimestriel", 3, 15000);
        Long ancre = jdbc.queryForObject(
                "INSERT INTO abonnement_boutique (boutique_id, plan_id, statut, date_debut, date_fin, auto_renew, created_at, updated_at) " +
                        "VALUES (?, ?, 'EXPIRED', ?, ?, FALSE, now(), now()) RETURNING id",
                Long.class, boutiqueId, mensuel,
                Timestamp.valueOf(LocalDate.now().minusMonths(2).atStartOfDay()),
                Timestamp.valueOf(LocalDate.now().minusMonths(1).atStartOfDay()));
        // Le client a envoyé 5000 mais a demandé 3 mois.
        paiementId = jdbc.queryForObject(
                "INSERT INTO abonnement_paiement (abonnement_id, reference, provider, mode_paiement, plan_code, montant, devise, statut, created_at) " +
                        "VALUES (?, 'SUB-ESSAI-FORMULE', 'ORANGE_MONEY', 'ORANGE_MONEY', 'ESSAI_3M', 15000, 'XOF', 'PENDING', now()) RETURNING id",
                Long.class, ancre);
    }

    @Test
    void leSuperadminAccordeLaFormuleCorrespondantAuMontantRecu() throws Exception {
        mockMvc.perform(valider("{\"planCode\":\"ESSAI_1M\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.planCode").value("ESSAI_1M"))
                .andExpect(jsonPath("$.formuleChangee").value(true));

        Map<String, Object> p = jdbc.queryForMap("SELECT statut, plan_code, montant, review_note FROM abonnement_paiement WHERE id = ?", paiementId);
        assertThat(p.get("statut")).isEqualTo("PAID");
        assertThat(p.get("plan_code")).isEqualTo("ESSAI_1M");
        assertThat(((Number) p.get("montant")).intValue()).isEqualTo(5000);
        assertThat(String.valueOf(p.get("review_note"))).contains("ESSAI_3M -> ESSAI_1M");

        Timestamp fin = jdbc.queryForObject(
                "SELECT ab.date_fin FROM abonnement_boutique ab JOIN abonnement_plan pl ON pl.id = ab.plan_id " +
                        "WHERE ab.boutique_id = ? AND ab.statut = 'ACTIVE' AND pl.code = 'ESSAI_1M'",
                Timestamp.class, boutiqueId);
        assertThat(fin.toLocalDateTime().toLocalDate()).isEqualTo(LocalDate.now().plusMonths(1));
    }

    @Test
    void sansChoix_laFormuleDemandeeEstGardee() throws Exception {
        mockMvc.perform(post("/api/admin/subscriptions/payments/" + paiementId + "/approve")
                        .with(user(SUPER).roles("SUPERADMIN")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.planCode").value("ESSAI_3M"))
                .andExpect(jsonPath("$.formuleChangee").value(false));
    }

    @Test
    void unPaiementDejaValideNeDonnePasDeuxFoisLesMois() throws Exception {
        mockMvc.perform(valider("{}")).andExpect(status().isOk());
        mockMvc.perform(valider("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Ce paiement a déjà été traité"));
        Integer actifs = jdbc.queryForObject(
                "SELECT COUNT(*) FROM abonnement_boutique WHERE boutique_id = ? AND statut = 'ACTIVE'", Integer.class, boutiqueId);
        assertThat(actifs).isEqualTo(1);
    }

    @Test
    void formuleInconnueRefusee_etLePaiementResteEnAttente() throws Exception {
        mockMvc.perform(valider("{\"planCode\":\"N_EXISTE_PAS\"}")).andExpect(status().isBadRequest());
        assertThat(jdbc.queryForObject("SELECT statut FROM abonnement_paiement WHERE id = ?", String.class, paiementId))
                .isEqualTo("PENDING");
    }

    @Test
    void leMontantLuEstGarde_etUnRecuDejaUtiliseEstRefuse() throws Exception {
        utilisateurBoutique("proprio-formule@test.local");
        // Le premier paiement (en attente) est validé, pour que la boutique puisse en envoyer un autre.
        mockMvc.perform(valider("{}")).andExpect(status().isOk());

        mockMvc.perform(envoiRecu("CI261226.1722.A01584"))
                .andExpect(status().isOk());
        Map<String, Object> p = jdbc.queryForMap(
                "SELECT montant_lu, numero_lu, id_recu, montant_conteste FROM abonnement_paiement WHERE id = (SELECT MAX(id) FROM abonnement_paiement)");
        assertThat(((Number) p.get("montant_lu")).intValue()).isEqualTo(5000);
        assertThat(p.get("numero_lu")).isEqualTo("74745669");
        assertThat(p.get("id_recu")).isEqualTo("CI2612261722A01584");
        assertThat(p.get("montant_conteste")).isEqualTo(false);

        // Le même reçu renvoyé : refusé, même écrit autrement.
        jdbc.update("UPDATE abonnement_paiement SET statut = 'PAID' WHERE id = (SELECT MAX(id) FROM abonnement_paiement)");
        mockMvc.perform(envoiRecu("ci2612261722a01584"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("déjà été envoyé")));
    }

    private org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder envoiRecu(String idRecu) {
        return org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart("/api/subscription/payments/manual-submit")
                .file(new org.springframework.mock.web.MockMultipartFile("receipt", "recu.jpg", "image/jpeg", new byte[]{1, 2, 3}))
                .param("planCode", "ESSAI_1M")
                .param("modePaiement", "ORANGE_MONEY")
                .param("montantLu", "5000")
                .param("numeroLu", "74745669")
                .param("idRecu", idRecu)
                .with(user("proprio-formule@test.local").roles("PROPRIETAIRE"));
    }

    private void utilisateurBoutique(String email) {
        Utilisateur u = new Utilisateur();
        u.setEmail(email);
        u.setNom(email);
        u.setStatut("on");
        u.setBoutique(em.find(Boutique.class, boutiqueId));
        Role r = roles.findByName("PROPRIETAIRE").orElseGet(() -> {
            Role n = new Role();
            n.setName("PROPRIETAIRE");
            return roles.save(n);
        });
        u.setRoles(new HashSet<>(Set.of(r)));
        em.persist(u);
        em.flush();
    }

    private org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder valider(String corps) {
        return post("/api/admin/subscriptions/payments/" + paiementId + "/approve")
                .contentType(MediaType.APPLICATION_JSON)
                .content(corps)
                .with(user(SUPER).roles("SUPERADMIN"));
    }

    private long plan(String code, String libelle, int mois, int prix) {
        return jdbc.queryForObject(
                "INSERT INTO abonnement_plan (code, libelle, duree_mois, prix, devise, actif, created_at, updated_at) " +
                        "VALUES (?, ?, ?, ?, 'XOF', TRUE, now(), now()) RETURNING id",
                Long.class, code, libelle, mois, prix);
    }

    private void superadmin() {
        Utilisateur u = new Utilisateur();
        u.setEmail(SUPER);
        u.setNom(SUPER);
        u.setStatut("on");
        Role r = roles.findByName("SUPERADMIN").orElseGet(() -> {
            Role n = new Role();
            n.setName("SUPERADMIN");
            return roles.save(n);
        });
        u.setRoles(new HashSet<>(Set.of(r)));
        em.persist(u);
        em.flush();
    }
}
