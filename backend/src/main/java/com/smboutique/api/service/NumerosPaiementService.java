package com.smboutique.api.service;

import jakarta.annotation.PostConstruct;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Numéros Mobile Money sur lesquels les boutiques paient leur abonnement.
 * Le superadmin les change depuis Configuration ; sans réglage, les anciens numéros restent.
 * La petite table est créée ici (et non par Hibernate) pour fonctionner aussi avec ddl-auto=validate.
 */
@Service
public class NumerosPaiementService {

    public static final Map<String, String> PAR_DEFAUT = Map.of(
            "ORANGE_MONEY", "74745669",
            "WAVE", "74745669",
            "MOBICASH", "67205736"
    );
    private static final String[] CANAUX = {"ORANGE_MONEY", "WAVE", "MOBICASH"};
    private static final String PREFIXE = "PAIEMENT_NUMERO_";

    private final JdbcTemplate jdbc;
    private volatile boolean tablePrete = false;

    public NumerosPaiementService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Au démarrage, hors de toute transaction : la table existe avant la première demande. */
    @PostConstruct
    void creerTableAuDemarrage() {
        try {
            preparerTable();
        } catch (Exception ignored) {
            // Réessayé à la première lecture ou au premier enregistrement.
        }
    }

    private void preparerTable() {
        if (tablePrete) return;
        jdbc.execute("CREATE TABLE IF NOT EXISTS parametre_application (" +
                "cle VARCHAR(100) PRIMARY KEY, valeur VARCHAR(255), modifie_le TIMESTAMP)");
        // Les numéros remplacés restent connus : un client a pu payer sur l'ancien juste avant le changement.
        jdbc.execute("CREATE TABLE IF NOT EXISTS numero_paiement_historique (" +
                "canal VARCHAR(20), numero VARCHAR(20), remplace_le TIMESTAMP)");
        tablePrete = true;
    }

    /** Les trois numéros, plus les anciennes clés ORANGE et MTN lues par les vieilles versions. */
    public Map<String, String> lire() {
        Map<String, String> enBase = new LinkedHashMap<>();
        try {
            preparerTable();
            jdbc.queryForList("SELECT cle, valeur FROM parametre_application WHERE cle LIKE ?", PREFIXE + "%")
                    .forEach(r -> enBase.put(String.valueOf(r.get("cle")), (String) r.get("valeur")));
        } catch (Exception ignored) {
            // Base indisponible : on montre les numéros par défaut plutôt que de bloquer le paiement.
        }
        Map<String, String> nums = new LinkedHashMap<>();
        for (String canal : CANAUX) {
            String valeur = enBase.get(PREFIXE + canal);
            nums.put(canal, valeur != null && !valeur.isBlank() ? valeur : PAR_DEFAUT.get(canal));
        }
        nums.put("ORANGE", nums.get("ORANGE_MONEY"));
        nums.put("MTN", nums.get("MOBICASH"));
        return nums;
    }

    public Map<String, String> enregistrer(Map<String, String> saisie) {
        if (saisie == null) throw new IllegalArgumentException("Aucun numéro reçu");
        Map<String, String> propres = new LinkedHashMap<>();
        for (String canal : CANAUX) {
            if (!saisie.containsKey(canal)) continue;
            String numero = nettoyer(saisie.get(canal));
            if (!numero.matches("\\+?[0-9]{8,15}")) {
                throw new IllegalArgumentException("Numéro " + libelle(canal) + " invalide : 8 à 15 chiffres attendus");
            }
            propres.put(canal, numero);
        }
        preparerTable();
        Map<String, String> avant = lire();
        Timestamp maintenant = Timestamp.valueOf(LocalDateTime.now());
        propres.forEach((canal, numero) -> {
            String ancien = avant.get(canal);
            if (ancien != null && !ancien.isBlank() && !ancien.equals(numero)) {
                jdbc.update("INSERT INTO numero_paiement_historique (canal, numero, remplace_le) VALUES (?, ?, ?)",
                        canal, ancien, maintenant);
            }
            int n = jdbc.update("UPDATE parametre_application SET valeur = ?, modifie_le = ? WHERE cle = ?",
                    numero, maintenant, PREFIXE + canal);
            if (n == 0) {
                jdbc.update("INSERT INTO parametre_application (cle, valeur, modifie_le) VALUES (?, ?, ?)",
                        PREFIXE + canal, numero, maintenant);
            }
        });
        return lire();
    }

    /** Anciens numéros (les plus récents d'abord), sans ceux qui sont de nouveau en service. */
    public List<Map<String, Object>> anciens() {
        try {
            preparerTable();
            Map<String, String> actuels = lire();
            List<Map<String, Object>> lignes = jdbc.queryForList(
                    "SELECT canal, numero, MAX(remplace_le) AS remplace_le FROM numero_paiement_historique " +
                            "GROUP BY canal, numero ORDER BY MAX(remplace_le) DESC");
            return lignes.stream()
                    .filter(l -> !actuels.containsValue(String.valueOf(l.get("numero"))))
                    .limit(30)
                    .map(l -> {
                        Map<String, Object> m = new LinkedHashMap<>();
                        m.put("canal", l.get("canal"));
                        m.put("numero", l.get("numero"));
                        m.put("remplaceLe", l.get("remplace_le"));
                        return m;
                    })
                    .toList();
        } catch (Exception e) {
            return List.of();
        }
    }

    private static String nettoyer(String brut) {
        return brut == null ? "" : brut.replaceAll("[\\s.\\-]", "");
    }

    private static String libelle(String canal) {
        return switch (canal) {
            case "ORANGE_MONEY" -> "Orange Money";
            case "WAVE" -> "Wave";
            default -> "MobiCash";
        };
    }
}
