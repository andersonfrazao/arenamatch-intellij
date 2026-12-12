package br.com.arenamatch.repository;

import br.com.arenamatch.entity.NotaFiscalEnvio;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface NotaFiscalEnvioRepository extends JpaRepository<NotaFiscalEnvio, Long> {
    Optional<NotaFiscalEnvio> findFirstByNotaFiscalIdOrderByEnviadoEmDescIdDesc(Long notaFiscalId);
    List<NotaFiscalEnvio> findByNotaFiscalIdOrderByEnviadoEmDesc(Long notaFiscalId);
}
