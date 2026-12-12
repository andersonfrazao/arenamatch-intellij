package br.com.arenamatch.repository;

import br.com.arenamatch.entity.Pagamento;
import br.com.arenamatch.enums.EstadoPagamento;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PagamentoRepository extends JpaRepository<Pagamento, Long> {
    Optional<Pagamento> findByPagamentoExterno(String pagamentoExterno);
    List<Pagamento> findByCobrancaIdOrderByIdAsc(Long cobrancaId);
    List<Pagamento> findByCobrancaIdIn(Collection<Long> cobrancaIds);
    Optional<Pagamento> findFirstByCobrancaIdAndEstadoAndDivergenciaIsNullOrderByIdAsc(Long cobrancaId, EstadoPagamento estado);
    List<Pagamento> findByDivergenciaIsNotNullOrderByIdDesc();
}
