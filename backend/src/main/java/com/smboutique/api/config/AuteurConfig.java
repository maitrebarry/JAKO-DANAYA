package com.smboutique.api.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.domain.AuditorAware;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

/** Remplit automatiquement les champs @CreatedBy avec l'utilisateur connecté qui crée le document. */
@Configuration
public class AuteurConfig {

    @Bean
    public AuditorAware<Long> auteurCourant(JdbcTemplate jdbc) {
        return () -> {
            Authentication auth = SecurityContextHolder.getContext().getAuthentication();
            if (auth == null || auth.getName() == null) return java.util.Optional.empty();
            // Lecture directe : une requête JPA ici relancerait l'enregistrement en cours.
            return jdbc.queryForList("SELECT id_utilisateur FROM utilisateur WHERE lower(email) = lower(?)", Long.class, auth.getName())
                    .stream().findFirst();
        };
    }
}
