package com.smboutique.api.repository;

import com.smboutique.api.model.Reception;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;
import java.util.List;

@Repository
public interface ReceptionRepository extends JpaRepository<Reception, Long> {
    List<Reception> findByBoutiqueId(Long boutiqueId);
    List<Reception> findByCommandeFournisseurId(Long commandeId);

    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("select e from Reception e where e.id = :id")
    java.util.Optional<Reception> findByIdForUpdate(@org.springframework.data.repository.query.Param("id") Long id);
}
