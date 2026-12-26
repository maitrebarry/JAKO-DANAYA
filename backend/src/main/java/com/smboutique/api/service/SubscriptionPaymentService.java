package com.smboutique.api.service;

import com.smboutique.api.model.Utilisateur;

import java.util.List;
import java.util.Map;

public interface SubscriptionPaymentService {
    List<Map<String, Object>> listPaymentsForUser(Utilisateur user);
    List<Map<String, Object>> listPaymentsForAdmin(String status);
    Map<String, Object> initiatePayment(Utilisateur user, String planCode, String provider);
    Map<String, Object> submitManualPayment(Utilisateur user, String planCode, String modePaiement, String transactionRef, String ownerNote, String preuveUrl);

    /** Même envoi, avec ce que la lecture automatique a trouvé sur la photo du reçu (tout facultatif). */
    Map<String, Object> submitManualPayment(Utilisateur user, String planCode, String modePaiement, String transactionRef,
                                            String ownerNote, String preuveUrl, LectureRecu lecture);

    /** Référence du paiement qui utilise déjà ce reçu (en attente ou validé), sinon null. */
    String paiementUtilisantLeRecu(String idRecu);

    record LectureRecu(java.math.BigDecimal montantLu, String numeroLu, String idRecu, boolean montantConteste) {
        public static LectureRecu depuis(String montantLu, String numeroLu, String idRecu, String montantConteste) {
            java.math.BigDecimal montant = null;
            try {
                if (montantLu != null && !montantLu.isBlank()) {
                    montant = new java.math.BigDecimal(montantLu.trim());
                    if (montant.signum() <= 0 || montant.compareTo(new java.math.BigDecimal("1000000000")) >= 0) montant = null;
                }
            } catch (NumberFormatException ignored) {
                montant = null;
            }
            String numero = numeroLu == null ? null : numeroLu.replaceAll("\\D", "");
            if (numero != null && (numero.isEmpty() || numero.length() > 15)) numero = null;
            String id = idRecu == null ? null : idRecu.toUpperCase().replaceAll("[^A-Z0-9]", "");
            if (id != null && (id.length() < 12 || id.length() > 64)) id = null; // identifiant lu à moitié : ignoré
            return new LectureRecu(montant, numero, id, "true".equalsIgnoreCase(montantConteste));
        }
    }
    Map<String, Object> simulateSuccess(Utilisateur user, Long paymentId);

    /** Valide le paiement ; planCodeChoisi (facultatif) remplace la formule demandée par le client. */
    Map<String, Object> simulateSuccess(Utilisateur user, Long paymentId, String planCodeChoisi);
    Map<String, Object> rejectPayment(Utilisateur user, Long paymentId, String reason);
}
