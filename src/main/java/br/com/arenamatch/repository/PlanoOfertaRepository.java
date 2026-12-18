package br.com.arenamatch.repository;

import br.com.arenamatch.entity.PlanoOferta;
import br.com.arenamatch.enums.Periodicidade;
import br.com.arenamatch.enums.PlanoAssinatura;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PlanoOfertaRepository extends JpaRepository<PlanoOferta, Long> {
    List<PlanoOferta> findByDisponivelVendaTrueOrderByPlanoAscPeriodicidadeAsc();
    Optional<PlanoOferta> findFirstByPlanoAndPeriodicidadeAndDisponivelVendaTrue(PlanoAssinatura plano, Periodicidade periodicidade);
}
