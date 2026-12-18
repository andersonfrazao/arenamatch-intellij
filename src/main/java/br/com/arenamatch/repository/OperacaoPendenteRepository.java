package br.com.arenamatch.repository;

import br.com.arenamatch.entity.OperacaoPendente;
import br.com.arenamatch.enums.EstadoOperacaoPendente;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface OperacaoPendenteRepository extends JpaRepository<OperacaoPendente, Long> {

    /** Participa da transação de quem chama; a chave de negócio impede comando ou e-mail repetido. */
    @Modifying
    @Query(value = """
            insert into operacao_pendente (tipo, usuario_id, assinatura_id, cobranca_id, pedido_id, ajuste_id,
                                           nota_fiscal_id, chave_negocio, parametros, estado, tentativas,
                                           proxima_execucao_em, criada_em)
            values (:tipo, :usuarioId, :assinaturaId, :cobrancaId, :pedidoId, :ajusteId, :notaFiscalId,
                    :chaveNegocio, cast(:parametros as jsonb), 'PENDENTE', 0, :agora, :agora)
            on conflict (chave_negocio) do nothing
            """, nativeQuery = true)
    int inserirSeNova(String tipo, Long usuarioId, Long assinaturaId, Long cobrancaId, Long pedidoId, Long ajusteId,
                      Long notaFiscalId, String chaveNegocio, String parametros, LocalDateTime agora);

    @Query(value = """
            select * from operacao_pendente
             where estado = 'PENDENTE'
               and proxima_execucao_em <= :agora
               and (bloqueado_ate is null or bloqueado_ate < :agora)
             order by id
             limit :limite
             for update skip locked
            """, nativeQuery = true)
    List<OperacaoPendente> travarLote(LocalDateTime agora, int limite);

    /** Operações presas em EM_EXECUCAO depois de uma queda voltam para a fila. */
    @Modifying
    @Query("""
            update OperacaoPendente o
               set o.estado = br.com.arenamatch.enums.EstadoOperacaoPendente.PENDENTE
             where o.estado = br.com.arenamatch.enums.EstadoOperacaoPendente.EM_EXECUCAO
               and o.bloqueadoAte < :agora
            """)
    int liberarTravadas(LocalDateTime agora);

    Optional<OperacaoPendente> findByChaveNegocio(String chaveNegocio);
    List<OperacaoPendente> findTop50ByEstadoInAndTentativasGreaterThanEqualOrderByIdDesc(
            java.util.Collection<EstadoOperacaoPendente> estados, int tentativas);
    long countByEstado(EstadoOperacaoPendente estado);
}
