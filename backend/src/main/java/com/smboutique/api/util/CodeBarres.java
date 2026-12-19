package com.smboutique.api.util;

/** Mise en forme unique des codes-barres, quelle que soit leur origine (scanner, saisie, Excel). */
public final class CodeBarres {

    private CodeBarres() {}

    /** Code prêt à enregistrer, ou null s'il est vide. */
    public static String nettoyer(String code) {
        if (code == null) return null;
        String propre = code.replaceAll("\\s+", "").toUpperCase(java.util.Locale.ROOT);
        return cle(propre).isEmpty() ? null : propre;
    }

    /** Clé de comparaison : les zéros de tête varient d'un scanner à l'autre et Excel les supprime. */
    public static String cle(String code) {
        return code == null ? "" : code.replaceFirst("^0+", "");
    }
}
