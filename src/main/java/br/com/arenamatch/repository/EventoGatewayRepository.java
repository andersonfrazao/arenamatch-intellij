package br.com.arenamatch.repository;

import br.com.arenamatch.entity.EventoGateway;
import br.com.arenamatch.enums.EstadoEventoGateway;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface EventoGatewayRepository extends JpaRepository<EventoGateway, Long> {

    /** Webhook repetido não duplica: UNIQUE (gateway, chave_evento). Devolve 1 se gravou, 0 se já existia. */
    @Modifying
    @Query(value = """
            insert into evento_gateway (gateway, ambiente, chave_evento, topico, acao, recurso_externo, payload,
                                        estado, tentativas, proxima_execucao_em, recebido_em)
            values (:gateway, :ambiente, :chaveEvento, :topico, :acao, :recursoExterno, cast(:payload as jsonb),
                    'PENDENTE', 0, :agora, :agora)
            on conflict (gateway, chave_evento) do nothing
            """, nativeQuery = true)
    int inserirSeNovo(String gateway, String ambiente, String chaveEvento, String topico, String acao,
                      String recursoExterno, String payload, LocalDateTime agora);

    /** Lote da fila; SKIP LOCKED mantém o job seguro com mais de uma instância. */
    @Query(value = """
            select * from evento_gateway
             where estado in ('PENDENTE', 'ERRO')
               and (proxima_execucao_em is null or proxima_execucao_em <= :agora)
               and (bloqueado_ate is null or bloqueado_ate < :agora)
               and tentativas < :maximoTentativas
             order by id
             limit :limite
             for update skip locked
            """, nativeQuery = true)
    List<EventoGateway> travarLote(LocalDateTime agora, int maximoTentativas, int limite);

    /** Evento que ficou EM_EXECUCAO depois de uma queda volta para a fila quando a trava vence. */
    @Modifying
    @Query(value = """
            update evento_gateway set estado = 'PENDENTE', bloqueado_ate = null
             where estado = 'EM_EXECUCAO' and bloqueado_ate < :agora
            """, nativeQuery = true)
    int liberarTravados(LocalDateTime agora);

    long countByEstado(EstadoEventoGateway estado);
    List<EventoGateway> findTop50ByEstadoOrderByIdDesc(EstadoEventoGateway estado);
    Optional<EventoGateway> findFirstByEstadoInOrderByRecebidoEmAsc(Collection<EstadoEventoGateway> estados);
}
