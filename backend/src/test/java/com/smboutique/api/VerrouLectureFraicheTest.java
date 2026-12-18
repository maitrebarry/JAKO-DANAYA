package com.smboutique.api;

import com.smboutique.api.model.Caisse;
import com.smboutique.api.repository.CaisseRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.assertThat;

/** Un verrou doit rendre la valeur actuelle en base, même si l'élément avait déjà été lu avant. */
@SpringBootTest
class VerrouLectureFraicheTest {

    @Autowired private CaisseRepository caisseRepository;
    @Autowired private PlatformTransactionManager txManager;

    @Test
    void verrou_relitLaValeurModifieeParUneAutreOperation() {
        Caisse creee = new Caisse();
        creee.setReference("VERROU");
        creee.setMontantTotal(1000);
        Long id = caisseRepository.save(creee).getId();

        TransactionTemplate autre = new TransactionTemplate(txManager);
        autre.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);

        new TransactionTemplate(txManager).executeWithoutResult(s -> {
            assertThat(caisseRepository.findById(id).orElseThrow().getMontantTotal()).isEqualTo(1000);
            autre.executeWithoutResult(s2 -> caisseRepository.findById(id).orElseThrow().setMontantTotal(1500));

            Caisse verrouillee = caisseRepository.findByIdForUpdate(id).orElseThrow();
            assertThat(verrouillee.getMontantTotal()).isEqualTo(1500);
            verrouillee.setMontantTotal(verrouillee.getMontantTotal() + 200);
        });
        assertThat(caisseRepository.findById(id).orElseThrow().getMontantTotal()).isEqualTo(1700);
        caisseRepository.deleteById(id);
    }
}
