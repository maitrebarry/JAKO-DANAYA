package com.smboutique.api.repository;

import com.smboutique.api.model.LigneReception;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;
import java.util.List;

@Repository
public interface LigneReceptionRepository extends JpaRepository<LigneReception, Long> {
    List<LigneReception> findByReceptionId(Long receptionId);

    @org.springframework.data.jpa.repository.Query("select count(l) from LigneReception l join l.reception r where l.produit.id = :produitId and r.boutique.id = :boutiqueId"
            + " and r.id <> :receptionId and r.dateReception > :date and (r.annule is null or r.annule = false)")
    long countReceptionsUlterieures(@org.springframework.data.repository.query.Param("produitId") Long produitId,
                                    @org.springframework.data.repository.query.Param("boutiqueId") Long boutiqueId,
                                    @org.springframework.data.repository.query.Param("receptionId") Long receptionId,
                                    @org.springframework.data.repository.query.Param("date") java.time.LocalDateTime date);
}
