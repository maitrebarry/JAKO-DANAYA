package com.smboutique.api.controller;

import com.smboutique.api.model.*;
import com.smboutique.api.repository.LigneCommandeRepository;
import com.smboutique.api.repository.CommandeFournisseurRepository;
import com.smboutique.api.repository.StockRepository;
import com.smboutique.api.service.*;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;
import org.springframework.http.ResponseEntity;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

public class CommandeFournisseurControllerTest {

    @Mock
    private CommandeFournisseurService commandeFournisseurService;

    @Mock
    private LigneCommandeRepository ligneCommandeRepository;

    @Mock
    private CommandeFournisseurRepository commandeFournisseurRepository;

    @Mock
    private StockRepository stockRepository;

    @Mock
    private UtilisateurService utilisateurService;

    @Mock
    private PaiementService paiementService;

    @Mock
    private ReceptionService receptionService;

    @Mock
    private LigneReceptionService ligneReceptionService;

    @Mock
    private MouvementService mouvementService;

    @Mock
    private com.smboutique.api.service.PdfService pdfService;

    @Mock
    private HttpServletResponse response;

    @Mock
    private com.smboutique.api.repository.ProduitEmballageRepository produitEmballageRepository;

    @InjectMocks
    private com.smboutique.api.controller.CommandeFournisseurController commandeController;

    @BeforeEach
    public void setUp() {
        MockitoAnnotations.openMocks(this);
        // Utilisateur de la boutique 10, autorisé à réceptionner
        Boutique boutiqueUser = new Boutique(); boutiqueUser.setId(10L);
        com.smboutique.api.model.Utilisateur receveur = new com.smboutique.api.model.Utilisateur();
        receveur.setId(3L); receveur.setBoutique(boutiqueUser);
        org.springframework.security.core.context.SecurityContextHolder.getContext().setAuthentication(
                new org.springframework.security.authentication.UsernamePasswordAuthenticationToken("receveur", "na"));
        when(utilisateurService.findByEmail("receveur")).thenReturn(Optional.of(receveur));
        when(utilisateurService.hasPermission(receveur, "RECEPTION_CREER")).thenReturn(true);
    }

    @Test
    public void enregistrerReception_createsReception_updatesStock_andCreatesMouvement() {
        // Setup commande and ligne
        CommandeFournisseur cmd = new CommandeFournisseur();
        cmd.setId(1L);
        Boutique b = new Boutique(); b.setId(10L);
        cmd.setBoutique(b);

        LigneCommande lc = new LigneCommande();
        lc.setId(50L);
        Stock stock = new Stock(); stock.setId(200L); stock.setQuantiteDisponible(5);
        Produit p = new Produit(); p.setId(300L); p.setPrixAchat(100);
        stock.setProduit(p);
        lc.setStock(stock);

        when(commandeFournisseurService.findByIdAndBoutiqueId(1L, 10L)).thenReturn(Optional.of(cmd));
        when(ligneCommandeRepository.findById(50L)).thenReturn(Optional.of(lc));
        when(stockRepository.findByIdForUpdate(200L)).thenReturn(Optional.of(stock));
        when(receptionService.save(any(Reception.class))).thenAnswer(inv -> {
            Reception r = inv.getArgument(0);
            r.setId(999L);
            return r;
        });

        // Prepare request with delta=3
        CommandeFournisseurController.ReceptionRequest req = new CommandeFournisseurController.ReceptionRequest();
        CommandeFournisseurController.ReceptionLigne rl = new CommandeFournisseurController.ReceptionLigne();
        rl.setLigneId(50L);
        rl.setQuantiteLivre(3);
        req.setLignes(java.util.List.of(rl));

        ResponseEntity<CommandeFournisseur> resp = commandeController.enregistrerReception(1L, req, 10L);
        assertEquals(200, resp.getStatusCode().value());

        // Verify stock updated
        verify(stockRepository, atLeastOnce()).save(argThat(s -> s.getId().equals(200L) && s.getQuantiteDisponible() == 8));

        // Verify a ligneReception was saved
        verify(ligneReceptionService, times(1)).save(any(LigneReception.class));

        // Verify a mouvement of type RECEPTION was created
        verify(mouvementService, times(1)).save(argThat(m -> "RECEPTION".equals(m.getTypeMouvement()) && m.getQuantite() == 3));
    }

    @Test
    public void create_with_quantiteConditionnement_sets_ligne_quantite_in_units() {
        // Prepare current user in security context
        org.springframework.security.core.Authentication auth = mock(org.springframework.security.core.Authentication.class);
        when(auth.getName()).thenReturn("testuser");
        org.springframework.security.core.context.SecurityContextHolder.getContext().setAuthentication(auth);

        Utilisateur u = new Utilisateur();
        u.setId(1L);
        Boutique b = new Boutique(); b.setId(10L);
        u.setBoutique(b);
        when(utilisateurService.findByEmail("testuser")).thenReturn(java.util.Optional.of(u));
        when(utilisateurService.hasPermission(u, "COMMANDE_CREER")).thenReturn(true);
        when(utilisateurService.hasPermission(u, "COMMANDE_MODIFIER")).thenReturn(true);

        // Prepare stock with product multiplicateur
        Stock stock = new Stock(); stock.setId(500L);
        Produit p = new Produit(); p.setId(600L); p.setNombreUnitesParConditionnement(4);
        stock.setProduit(p);
        when(stockRepository.findById(500L)).thenReturn(Optional.of(stock));

        // Prepare request with quantiteConditionnement=2 -> expected units = 8
        CommandeFournisseurRequest req = new CommandeFournisseurRequest();
        req.setReference("REF-1");
        req.setDateCommande("2026-01-01 10:00");
        CommandeFournisseurRequest.FournisseurDTO fd = new CommandeFournisseurRequest.FournisseurDTO();
        fd.setId(123L);
        req.setFournisseur(fd);
        req.setTotal(8000);
        CommandeFournisseurRequest.ProduitSelectionne ps = new CommandeFournisseurRequest.ProduitSelectionne();
        ps.setId_stock(500L);
        ps.setQuantiteConditionnement(2);
        ps.setPrix(1000);
        req.setProduitsSelectionnes(java.util.List.of(ps));

        when(commandeFournisseurService.save(any(CommandeFournisseur.class))).thenAnswer(invocation -> {
            CommandeFournisseur c = invocation.getArgument(0);
            // debug assertion: ensure controller set quantiteConditionnement on the created ligne before save
            assertNotNull(c.getLignes());
            assertEquals(1, c.getLignes().size());
            assertEquals(Integer.valueOf(2), c.getLignes().get(0).getQuantiteConditionnement());
            c.setId(777L);
            return c;
        });

        ResponseEntity<CommandeFournisseur> resp = commandeController.createCommandeFournisseur(req);
        assertEquals(200, resp.getStatusCode().value());
        CommandeFournisseur saved = resp.getBody();
        assertEquals(1, saved.getLignes().size());
        LigneCommande lcSaved = saved.getLignes().get(0);
        assertEquals(8, lcSaved.getQuantite());
        assertEquals(2, lcSaved.getQuantiteConditionnement());
        assertEquals(1000, lcSaved.getNewPrice());
    }

    @Test
    public void update_with_quantiteConditionnement_updates_existing_ligne_quantity() {
        // Setup authenticated user
        org.springframework.security.core.Authentication auth = mock(org.springframework.security.core.Authentication.class);
        when(auth.getName()).thenReturn("testuser2");
        org.springframework.security.core.context.SecurityContextHolder.getContext().setAuthentication(auth);

        Utilisateur u = new Utilisateur();
        u.setId(2L);
        Boutique b = new Boutique(); b.setId(20L);
        u.setBoutique(b);
        when(utilisateurService.findByEmail("testuser2")).thenReturn(java.util.Optional.of(u));
        when(utilisateurService.hasPermission(u, "COMMANDE_CREER")).thenReturn(true);
        when(utilisateurService.hasPermission(u, "COMMANDE_MODIFIER")).thenReturn(true);

        // Existing commande with one ligne
        CommandeFournisseur cmd = new CommandeFournisseur(); cmd.setId(888L); cmd.setBoutique(b);
        LigneCommande existing = new LigneCommande(); existing.setId(100L);
        Stock stk = new Stock(); stk.setId(400L); Produit prod = new Produit(); prod.setId(401L); prod.setNombreUnitesParConditionnement(5); stk.setProduit(prod); existing.setStock(stk); existing.setQuantite(2);
        when(commandeFournisseurService.findById(888L)).thenReturn(java.util.Optional.of(cmd));
        when(ligneCommandeRepository.findByCommandeFournisseurId(888L)).thenReturn(java.util.List.of(existing));

        // Prepare update request with quantiteConditionnement=3 for same stock
        CommandeFournisseurRequest reqUpd = new CommandeFournisseurRequest();
        reqUpd.setReference("REF-UPD");
        reqUpd.setDateCommande("2026-01-02 12:00");
        reqUpd.setTotal(15000);
        CommandeFournisseurRequest.ProduitSelectionne psel = new CommandeFournisseurRequest.ProduitSelectionne();
        psel.setId_stock(400L);
        psel.setQuantiteConditionnement(3);
        psel.setPrix(500);
        reqUpd.setProduitsSelectionnes(java.util.List.of(psel));

        when(commandeFournisseurService.save(any(CommandeFournisseur.class))).thenAnswer(inv -> inv.getArgument(0));

        ResponseEntity<?> resp = commandeController.updateCommandeFournisseur(888L, reqUpd);
        assertEquals(200, resp.getStatusCode().value());
        // verify that existing ligne has been updated to quantite=15
        verify(ligneCommandeRepository, atLeastOnce()).save(argThat(l -> l.getQuantite() == 15));
    }

    @Test
    public void convertToDTO_preserves_wall_time_without_offset() throws Exception {
        CommandeFournisseur cmd = new CommandeFournisseur();
        cmd.setId(9999L);
        java.time.LocalDateTime dt = java.time.LocalDateTime.of(2026, 1, 5, 11, 2, 0);
        cmd.setDateCommande(dt);
        cmd.setTotal(0);

        java.lang.reflect.Method m = com.smboutique.api.controller.CommandeFournisseurController.class.getDeclaredMethod("convertToDTO", com.smboutique.api.model.CommandeFournisseur.class);
        m.setAccessible(true);
        com.smboutique.api.dto.CommandeFournisseurDTO dto = (com.smboutique.api.dto.CommandeFournisseurDTO) m.invoke(commandeController, cmd);
        assertNotNull(dto);
        assertEquals("2026-01-05 11:02:00", dto.getDateCommande());
    }

    @Test
    public void convertToDTO_sets_depot_from_stock_scope() throws Exception {
        CommandeFournisseur cmd = new CommandeFournisseur();
        cmd.setId(2000L);
        cmd.setTotal(0);
        LigneCommande lc = new LigneCommande(); lc.setId(10L); lc.setQuantite(0);
        Stock s = new Stock(); s.setId(20L);
        com.smboutique.api.model.Magasin m = new com.smboutique.api.model.Magasin(); m.setNom("MagasinX");
        s.setMagasin(m);
        lc.setStock(s);
        cmd.setLignes(java.util.List.of(lc));

        java.lang.reflect.Method mth = com.smboutique.api.controller.CommandeFournisseurController.class.getDeclaredMethod("convertToDTO", com.smboutique.api.model.CommandeFournisseur.class);
        mth.setAccessible(true);
        com.smboutique.api.dto.CommandeFournisseurDTO dto = (com.smboutique.api.dto.CommandeFournisseurDTO) mth.invoke(commandeController, cmd);
        assertNotNull(dto);
        assertNotNull(dto.getLignes());
        assertEquals(1, dto.getLignes().size());
        assertEquals("MagasinX", dto.getLignes().get(0).getDepot());

        // Now test boutique fallback
        com.smboutique.api.model.Magasin nullM = null;
        s.setMagasin(nullM);
        com.smboutique.api.model.Boutique b = new com.smboutique.api.model.Boutique(); b.setNom("BoutiqueY");
        s.setBoutique(b);
        dto = (com.smboutique.api.dto.CommandeFournisseurDTO) mth.invoke(commandeController, cmd);
        assertEquals("BoutiqueY", dto.getLignes().get(0).getDepot());
    }

    @Test
    public void testGetCommandePdfLogsMouvement() throws Exception {
        CommandeFournisseur c = new CommandeFournisseur();
        c.setId(11L);
        com.smboutique.api.model.Boutique b = new com.smboutique.api.model.Boutique();
        b.setId(2L);
        c.setBoutique(b);
        c.setTotal(12345);

        when(commandeFournisseurService.findById(11L)).thenReturn(Optional.of(c));

        commandeController.getCommandePdf(11L, response);

        verify(pdfService, times(1)).writeCommandePdf(11L, response);
        verify(mouvementService, times(1)).log(eq("DOCUMENT"), eq("COMMANDE_FOURNISSEUR_PDF"), anyString(), eq(11L), eq(2L), isNull(), any(), eq(Double.valueOf(12345)));
    }
}
