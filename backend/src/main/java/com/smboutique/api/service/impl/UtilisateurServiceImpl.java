package com.smboutique.api.service.impl;

import com.smboutique.api.model.Utilisateur;
import com.smboutique.api.repository.UtilisateurRepository;
import com.smboutique.api.service.UtilisateurService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import java.util.List;
import java.util.Optional;

@Service
public class UtilisateurServiceImpl implements UtilisateurService {

    @Autowired
    private UtilisateurRepository utilisateurRepository;

    @Autowired
    private com.smboutique.api.repository.BoutiqueRepository boutiqueRepository;

    @Override
    public List<Utilisateur> findAll() {
        return utilisateurRepository.findAll();
    }

    @Override
    public List<Utilisateur> findAllByBoutiqueId(Long boutiqueId) {
        if (boutiqueId == null) {
            return List.of();
        }
        return utilisateurRepository.findByBoutiqueId(boutiqueId);
    }

    @Override
    public Optional<Utilisateur> findById(Long id) {
        return utilisateurRepository.findById(id);
    }

    @Override
    public Optional<Utilisateur> findByPseudo(String pseudo) {
        return utilisateurRepository.findByPseudo(pseudo);
    }

    @Override
    public Optional<Utilisateur> findByEmail(String email) {
        Optional<Utilisateur> trouve = utilisateurRepository.findByEmailIgnoreCase(email == null ? null : email.trim());
        trouve.filter(com.smboutique.api.security.BoutiqueAccess::isSuperAdmin).ifPresent(u -> {
            Long id = com.smboutique.api.security.BoutiqueChoisie.courante();
            u.setBoutiqueChoisie(id == null ? null : boutiqueRepository.findById(id).orElse(null));
        });
        return trouve;
    }

    @Override
    public Utilisateur save(Utilisateur utilisateur) {
        return utilisateurRepository.save(utilisateur);
    }

    @Override
    public void deleteById(Long id) {
        utilisateurRepository.deleteById(id);
    }

    @Override
    public boolean hasPermission(Utilisateur utilisateur, String permissionName) {
        if (utilisateur == null || permissionName == null) return false;
        String name = permissionName.trim();
        // Check direct permissions
        if (utilisateur.getPermissions() != null) {
            boolean direct = utilisateur.getPermissions().stream().anyMatch(p -> name.equals(p.getName()));
            if (direct) return true;
        }
        // Check role permissions
        if (utilisateur.getRoles() != null) {
            for (com.smboutique.api.model.Role r : utilisateur.getRoles()) {
                if (r.getPermissions() != null) {
                    boolean found = r.getPermissions().stream().anyMatch(p -> name.equals(p.getName()));
                    if (found) return true;
                }
            }
        }
        return false;
    }
}
