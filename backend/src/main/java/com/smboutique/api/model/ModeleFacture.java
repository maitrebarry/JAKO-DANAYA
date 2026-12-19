package com.smboutique.api.model;

import java.util.List;
import java.util.Locale;

/** Modèles et formats de facture proposés aux boutiques ; leur style est dans fragments/receipt_style.html. */
public final class ModeleFacture {

    public static final List<String> MODELES = List.of("CLASSIQUE", "MODERNE", "ELEGANT", "SIMPLE");
    public static final List<String> FORMATS = List.of("A4", "A5");

    private ModeleFacture() {}

    /** Modèle de la boutique, classique si elle n'a rien choisi. */
    public static String modele(Boutique b) {
        String v = b == null ? null : lire(b.getModeleFacture(), MODELES);
        return v != null ? v : "CLASSIQUE";
    }

    public static String format(Boutique b) {
        String v = b == null ? null : lire(b.getFormatFacture(), FORMATS);
        return v != null ? v : "A4";
    }

    /** Valeur reconnue, en majuscules, ou null. */
    public static String lire(String valeur, List<String> permises) {
        String v = valeur == null ? null : valeur.trim().toUpperCase(Locale.ROOT);
        return v != null && permises.contains(v) ? v : null;
    }
}
