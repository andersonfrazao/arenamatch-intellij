package br.com.arenamatch.repository;

import br.com.arenamatch.entity.PedidoCancelamento;
import br.com.arenamatch.enums.EstadoPedidoCancelamento;
import br.com.arenamatch.enums.TipoPedidoCancelamento;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface PedidoCancelamentoRepository extends JpaRepository<PedidoCancelamento, Long> {
    Optional<PedidoCancelamento> findFirstByAssinaturaIdAndTipoAndEstadoNot(Long assinaturaId, TipoPedidoCancelamento tipo,
                                                                            EstadoPedidoCancelamento estado);
    boolean existsByUsuarioIdAndTipoAndEstadoInAndRecebidoEmAfter(Long usuarioId, TipoPedidoCancelamento tipo,
                                                                  Collection<EstadoPedidoCancelamento> estados,
                                                                  LocalDateTime desde);
    List<PedidoCancelamento> findByUsuarioIdOrderByRecebidoEmDesc(Long usuarioId);
    List<PedidoCancelamento> findByEstadoInAndRecebidoEmBefore(Collection<EstadoPedidoCancelamento> estados, LocalDateTime antes);

    @Query(value = "select nextval('seq_protocolo_cancelamento')", nativeQuery = true)
    Long proximoNumeroProtocolo();
}
