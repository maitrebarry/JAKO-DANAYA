package com.smboutique.api.controller;

import com.smboutique.api.model.Boutique;
import com.smboutique.api.model.Role;
import com.smboutique.api.model.Utilisateur;
import com.smboutique.api.model.Vente;
import com.smboutique.api.repository.RoleRepository;
import com.smboutique.api.service.PdfService;
import jakarta.persistence.EntityManager;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashSet;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class ModeleFactureTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private EntityManager em;
    @Autowired private RoleRepository roles;
    @Autowired private PdfService pdf;

    private Boutique a;
    private Boutique b;

    @BeforeEach
    void setUp() {
        a = boutique("A");
        b = boutique("B");
        utilisateur("admin@test.local", a, null);
        utilisateur("super@test.local", null, "SUPERADMIN");
    }

    @Test
    void parDefaut_classiqueA4_puisLeChoixEstGarde_pourCetteBoutiqueSeulement() throws Exception {
        mockMvc.perform(admin(get("/api/modele-facture"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.modele").value("CLASSIQUE")).andExpect(jsonPath("$.format").value("A4"));
        mockMvc.perform(admin(choix("MODERNE", "A5"))).andExpect(status().isOk());
        mockMvc.perform(admin(get("/api/modele-facture")))
                .andExpect(jsonPath("$.modele").value("MODERNE")).andExpect(jsonPath("$.format").value("A5"));
        em.flush();
        em.clear();
        assertThat(em.find(Boutique.class, b.getId()).getModeleFacture()).isNull();
    }

    @Test
    void modeleInconnu_ouVendeur_refuse() throws Exception {
        mockMvc.perform(admin(choix("AUTRE", "A4"))).andExpect(status().isBadRequest());
        mockMvc.perform(admin(choix("SIMPLE", "A3"))).andExpect(status().isBadRequest());
        mockMvc.perform(choix("SIMPLE", "A4").with(user("admin@test.local").roles("VENDEUR"))).andExpect(status().isForbidden());
    }

    @Test
    void superadmin_agitSurLaBoutiqueChoisie() throws Exception {
        mockMvc.perform(choix("SIMPLE", "A4").with(user("super@test.local").roles("SUPERADMIN"))).andExpect(status().isBadRequest());
        mockMvc.perform(choix("SIMPLE", "A4").header("X-Boutique-Id", b.getId()).with(user("super@test.local").roles("SUPERADMIN")))
                .andExpect(status().isOk());
        em.flush();
        em.clear();
        assertThat(em.find(Boutique.class, b.getId()).getModeleFacture()).isEqualTo("SIMPLE");
        assertThat(em.find(Boutique.class, a.getId()).getModeleFacture()).isNull();
    }

    @Test
    void apercu_auBonFormat_pourChaqueModele() throws Exception {
        for (String modele : new String[]{"CLASSIQUE", "MODERNE", "ELEGANT", "SIMPLE"}) {
            assertFormat(apercu(modele, "A4"), PDRectangle.A4);
            assertFormat(apercu(modele, "A5"), PDRectangle.A5);
        }
    }

    @Test
    void factureDeVente_suitLeChoixDeLaBoutique() throws Exception {
        Vente v = new Vente();
        v.setBoutique(a);
        v.setMontantTotal(1000);
        em.persist(v);
        assertFormat(facture(v), PDRectangle.A4);
        a.setFormatFacture("A5");
        a.setModeleFacture("ELEGANT");
        assertFormat(facture(v), PDRectangle.A5);
    }

    @Test
    void logo_reduit_puisEnregistre_etFichierQuiNestPasUneImageRefuse() throws Exception {
        java.awt.image.BufferedImage photo = new java.awt.image.BufferedImage(4000, 2000, java.awt.image.BufferedImage.TYPE_INT_RGB);
        java.io.ByteArrayOutputStream sortie = new java.io.ByteArrayOutputStream();
        javax.imageio.ImageIO.write(photo, "jpg", sortie);
        MockMultipartFile bon = new MockMultipartFile("logo", "../../x.jsp", "image/jpeg", sortie.toByteArray());
        MockMultipartFile faux = new MockMultipartFile("logo", "x.png", "image/png", "<svg/>".getBytes());

        mockMvc.perform(admin(multipart("/api/modele-facture/logo").file(faux))).andExpect(status().isBadRequest());
        mockMvc.perform(admin(multipart("/api/modele-facture/apercu").file(bon).param("modele", "MODERNE").param("format", "A5")))
                .andExpect(status().isOk());
        assertThat(a.getLogo()).isNull(); // l'aperçu n'enregistre rien

        mockMvc.perform(admin(multipart("/api/modele-facture/logo").file(bon))).andExpect(status().isOk());
        assertThat(a.getLogo()).startsWith("/uploads/logos/").endsWith("_logo.jpg");
        java.nio.file.Path fichier = java.nio.file.Path.of(a.getLogo().substring(1));
        try {
            assertThat(javax.imageio.ImageIO.read(fichier.toFile()).getWidth()).isEqualTo(1200);
        } finally {
            java.nio.file.Files.deleteIfExists(fichier);
        }
    }

    private byte[] facture(Vente v) throws Exception {
        MockHttpServletResponse r = new MockHttpServletResponse();
        pdf.writeVentePdf(v.getId(), r);
        return r.getContentAsByteArray();
    }

    private byte[] apercu(String modele, String format) throws Exception {
        return mockMvc.perform(admin(post("/api/modele-facture/apercu").param("modele", modele).param("format", format)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray();
    }

    private static void assertFormat(byte[] contenu, PDRectangle attendu) throws Exception {
        try (PDDocument doc = PDDocument.load(contenu)) {
            assertThat(doc.getNumberOfPages()).isEqualTo(1);
            assertThat(doc.getPage(0).getMediaBox().getWidth()).isCloseTo(attendu.getWidth(), within(2f));
            assertThat(doc.getPage(0).getMediaBox().getHeight()).isCloseTo(attendu.getHeight(), within(2f));
        }
    }

    private static MockHttpServletRequestBuilder choix(String modele, String format) {
        return put("/api/modele-facture").contentType(MediaType.APPLICATION_JSON)
                .content("{\"modele\":\"" + modele + "\",\"format\":\"" + format + "\"}");
    }

    private static org.springframework.test.web.servlet.RequestBuilder admin(MockHttpServletRequestBuilder r) {
        return r.with(user("admin@test.local").roles("ADMINISTRATEUR"));
    }

    private Boutique boutique(String nom) {
        Boutique x = new Boutique();
        x.setNom(nom);
        em.persist(x);
        return x;
    }

    private void utilisateur(String email, Boutique boutique, String role) {
        Utilisateur u = new Utilisateur();
        u.setEmail(email);
        u.setNom(email);
        u.setStatut("on");
        u.setBoutique(boutique);
        if (role != null) {
            Role r = roles.findByName(role).orElseGet(() -> {
                Role n = new Role();
                n.setName(role);
                return roles.save(n);
            });
            u.setRoles(new HashSet<>(Set.of(r)));
        }
        em.persist(u);
        em.flush();
    }
}
