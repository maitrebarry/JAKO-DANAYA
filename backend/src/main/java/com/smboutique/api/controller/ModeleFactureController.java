package com.smboutique.api.controller;

import com.smboutique.api.model.Boutique;
import com.smboutique.api.model.ModeleFacture;
import com.smboutique.api.model.Utilisateur;
import com.smboutique.api.repository.BoutiqueRepository;
import com.smboutique.api.security.BoutiqueAccessInterceptor;
import com.smboutique.api.service.PdfService;
import com.smboutique.api.service.UtilisateurService;
import com.smboutique.api.util.LogoImage;
import com.smboutique.api.util.UploadNames;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import java.util.Map;

/** Modèle, format et logo des factures de la boutique de l'utilisateur (ou de celle choisie par le superadmin). */
@RestController
@RequestMapping("/api/modele-facture")
@PreAuthorize("hasAnyRole('SUPERADMIN','ADMINISTRATEUR','PROPRIETAIRE')")
public class ModeleFactureController {

    private final BoutiqueRepository boutiques;
    private final UtilisateurService utilisateurs;
    private final PdfService pdf;

    public ModeleFactureController(BoutiqueRepository boutiques, UtilisateurService utilisateurs, PdfService pdf) {
        this.boutiques = boutiques;
        this.utilisateurs = utilisateurs;
        this.pdf = pdf;
    }

    @GetMapping
    public Map<String, String> lire(Authentication auth) {
        return reponse(boutique(auth));
    }

    @PutMapping
    public Map<String, String> choisir(@RequestBody Map<String, String> choix, Authentication auth) {
        Boutique b = boutique(auth);
        b.setModeleFacture(valide(choix.get("modele"), ModeleFacture.MODELES));
        b.setFormatFacture(valide(choix.get("format"), ModeleFacture.FORMATS));
        return reponse(boutiques.save(b));
    }

    /** Facture d'exemple ; avec un nouveau logo s'il est fourni, sans rien enregistrer. */
    @PostMapping("/apercu")
    public void apercu(@RequestParam String modele, @RequestParam String format,
                       @RequestParam(required = false) MultipartFile logo, Authentication auth,
                       HttpServletResponse response) throws IOException {
        Boutique b = boutique(auth);
        pdf.writeApercuModele(b, valide(modele, ModeleFacture.MODELES), valide(format, ModeleFacture.FORMATS),
                logo == null ? null : image(logo), response);
    }

    @PostMapping("/logo")
    public Map<String, String> changerLogo(@RequestParam MultipartFile logo, Authentication auth) throws IOException {
        Boutique b = boutique(auth);
        LogoImage image = image(logo);
        Path dossier = Paths.get("uploads/logos");
        Files.createDirectories(dossier);
        String nom = UploadNames.unique("logo." + image.extension());
        Files.write(dossier.resolve(nom), image.contenu());
        b.setLogo("/uploads/logos/" + nom);
        return reponse(boutiques.save(b));
    }

    @ExceptionHandler(ResponseStatusException.class)
    ResponseEntity<Map<String, String>> refus(ResponseStatusException e) {
        return ResponseEntity.status(e.getStatusCode()).body(Map.of("error", String.valueOf(e.getReason())));
    }

    private static Map<String, String> reponse(Boutique b) {
        return Map.of("modele", ModeleFacture.modele(b), "format", ModeleFacture.format(b),
                "logo", b.getLogo() == null ? "" : b.getLogo());
    }

    private static String valide(String valeur, List<String> permises) {
        String v = ModeleFacture.lire(valeur, permises);
        if (v == null) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Modèle ou format de facture inconnu");
        return v;
    }

    private static LogoImage image(MultipartFile fichier) throws IOException {
        LogoImage image = LogoImage.lire(fichier.getBytes());
        if (image == null) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Ce fichier n'est pas une image PNG ou JPEG");
        return image;
    }

    private Boutique boutique(Authentication auth) {
        Utilisateur u = utilisateurs.findByEmail(auth.getName())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Utilisateur introuvable"));
        if (u.getBoutique() == null) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, BoutiqueAccessInterceptor.CHOISIR_BOUTIQUE);
        return boutiques.findById(u.getBoutique().getId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Boutique introuvable"));
    }
}
