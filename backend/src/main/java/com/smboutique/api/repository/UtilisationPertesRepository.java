package com.smboutique.api.repository;

import com.smboutique.api.model.UtilisationPertes;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface UtilisationPertesRepository extends JpaRepository<UtilisationPertes, Long> {
    java.util.Optional<UtilisationPertes> findByMouvementId(Long mouvementId);
    void deleteByMouvementId(Long mouvementId);

    // Les anciennes fiches n'ont pas de boutique : on la retrouve par le magasin ou le mouvement.
    @org.springframework.data.jpa.repository.Query("select e from UtilisationPertes e left join e.boutique b left join e.magasin m left join m.boutique mb"
            + " left join Mouvement v on v.id = e.mouvementId left join v.boutique vb where coalesce(b.id, mb.id, vb.id) = :boutiqueId")
    java.util.List<UtilisationPertes> findByBoutiqueProprietaire(@org.springframework.data.repository.query.Param("boutiqueId") Long boutiqueId);
}
