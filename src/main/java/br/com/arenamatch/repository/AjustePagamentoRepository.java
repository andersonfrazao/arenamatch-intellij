package br.com.arenamatch.repository;

import br.com.arenamatch.entity.AjustePagamento;
import br.com.arenamatch.enums.EstadoAjustePagamento;
import br.com.arenamatch.enums.TipoAjustePagamento;
import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface AjustePagamentoRepository extends JpaRepository<AjustePagamento, Long> {
    List<AjustePagamento> findByPagamentoIdOrderByIdAsc(Long pagamentoId);
    List<AjustePagamento> findByPagamentoIdIn(Collection<Long> pagamentoIds);
    List<AjustePagamento> findByEstadoIn(Collection<EstadoAjustePagamento> estados);
    List<AjustePagamento> findByTipoAndEstadoIn(TipoAjustePagamento tipo, Collection<EstadoAjustePagamento> estados);

    /** Devoluções em andamento ou confirmadas: a soma nunca passa do valor do pagamento. */
    @Query("""
            select coalesce(sum(a.valor), 0) from AjustePagamento a
             where a.pagamentoId = :pagamentoId
               and a.tipo in (br.com.arenamatch.enums.TipoAjustePagamento.DEVOLUCAO_ARREPENDIMENTO,
                              br.com.arenamatch.enums.TipoAjustePagamento.DEVOLUCAO_DUPLICIDADE,
                              br.com.arenamatch.enums.TipoAjustePagamento.DEVOLUCAO_POS_CANCELAMENTO,
                              br.com.arenamatch.enums.TipoAjustePagamento.ESTORNO_EXTERNO)
               and a.estado in (br.com.arenamatch.enums.EstadoAjustePagamento.SOLICITADO,
                                br.com.arenamatch.enums.EstadoAjustePagamento.PROCESSANDO,
                                br.com.arenamatch.enums.EstadoAjustePagamento.CONFIRMADO)
            """)
    BigDecimal somarDevolucoes(Long pagamentoId);
}
