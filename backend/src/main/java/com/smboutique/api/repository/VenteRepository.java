package com.smboutique.api.repository;

import com.smboutique.api.model.Vente;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface VenteRepository extends JpaRepository<Vente, Long> {
    java.util.List<Vente> findByBoutiqueId(Long boutiqueId);

    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("select e from Vente e where e.id = :id")
    java.util.Optional<Vente> findByIdForUpdate(@org.springframework.data.repository.query.Param("id") Long id);
}
