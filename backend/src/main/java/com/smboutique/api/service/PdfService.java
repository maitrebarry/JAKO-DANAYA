package com.smboutique.api.service;

import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;

public interface PdfService {
    void writeCommandePdf(Long commandeId, HttpServletResponse response) throws IOException;
    void writeCommandeClientPdf(Long commandeId, HttpServletResponse response) throws IOException;
    void writeReceptionPdf(Long receptionId, HttpServletResponse response) throws IOException;
    void writePaiementPdf(Long paiementId, HttpServletResponse response) throws IOException;
    void writePaiementClientPdf(Long paiementId, HttpServletResponse response) throws IOException;
    // Write a PDF for a caisse transaction (when not linked to a paiement)
    void writeCaisseTransactionPdf(Long transactionId, HttpServletResponse response) throws IOException;
    void writeLivraisonPdf(Long livraisonId, HttpServletResponse response) throws IOException;
    void writeDepensePdf(Long depenseId, HttpServletResponse response) throws IOException;
    // Write a PDF for a cash sale (Vente)
    void writeVentePdf(Long venteId, jakarta.servlet.http.HttpServletResponse response) throws IOException;

    // Generic helper to write arbitrary HTML as PDF (filename should include extension)
    void writeHtmlPdf(String filename, String html, jakarta.servlet.http.HttpServletResponse response) throws IOException;

    /** Facture d'exemple de la boutique, pour choisir un modèle ; nouveauLogo remplace le logo actuel s'il est fourni. */
    void writeApercuModele(com.smboutique.api.model.Boutique boutique, String modele, String format, com.smboutique.api.util.LogoImage nouveauLogo, HttpServletResponse response) throws IOException;

    // Rapport PDFs
    void writeRapportVentesPdf(String filename, java.time.LocalDate from, java.time.LocalDate to, Long boutiqueId, jakarta.servlet.http.HttpServletResponse response) throws IOException;
    void writeRapportStockPdf(String filename, Long boutiqueId, jakarta.servlet.http.HttpServletResponse response) throws IOException;
    void writeRapportValeurStockPdf(String filename, Long boutiqueId, jakarta.servlet.http.HttpServletResponse response) throws IOException;
    void writeRapportTopProduitsPdf(String filename, java.time.LocalDate from, java.time.LocalDate to, Long boutiqueId, int limit, jakarta.servlet.http.HttpServletResponse response) throws IOException;

    // Write a PDF for an Inventaire
    void writeInventairePdf(Long inventaireId, jakarta.servlet.http.HttpServletResponse response) throws IOException;
}
