package br.com.arenamatch.repository;

import br.com.arenamatch.entity.Cobranca;
import br.com.arenamatch.enums.EstadoCobranca;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CobrancaRepository extends JpaRepository<Cobranca, Long> {
    Optional<Cobranca> findByReferencia(UUID referencia);
    Optional<Cobranca> findByFaturaExterna(String faturaExterna);
    Optional<Cobranca> findByAssinaturaIdAndSequencia(Long assinaturaId, Integer sequencia);
    Optional<Cobranca> findFirstByAssinaturaIdOrderBySequenciaDesc(Long assinaturaId);
    List<Cobranca> findByAssinaturaIdOrderBySequenciaAsc(Long assinaturaId);
    List<Cobranca> findByAssinaturaIdAndEstadoOrderBySequenciaAsc(Long assinaturaId, EstadoCobranca estado);
    List<Cobranca> findByAssinaturaIdInOrderByIdDesc(Collection<Long> assinaturaIds);
    List<Cobranca> findByEstadoAndCheckoutExpiraEmLessThanEqual(EstadoCobranca estado, LocalDateTime agora);
    List<Cobranca> findByEstadoAndCheckoutExternoIsNotNull(EstadoCobranca estado);
}
