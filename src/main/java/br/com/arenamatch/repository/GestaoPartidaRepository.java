package br.com.arenamatch.repository;

import br.com.arenamatch.entity.GestaoPartida;
import br.com.arenamatch.enums.StatusGestaoPartida;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface GestaoPartidaRepository extends JpaRepository<GestaoPartida, Long> {

    /** Linha do histórico de jogos da Gestão de Time: origem MATCH (partida) ou MANUAL (jogo registrado). */
    interface JogoGestaoProjection {
        String getOrigem();
        Long getId();
    }

    Optional<GestaoPartida> findByPartidaIdAndTimeId(Long partidaId, Long timeId);

    Optional<GestaoPartida> findByPartidaExternaIdAndTimeId(Long partidaExternaId, Long timeId);

    List<GestaoPartida> findByTimeIdAndStatusOrderByDataAlteracaoDesc(Long timeId, StatusGestaoPartida status);

    List<GestaoPartida> findByTimeIdAndPartidaIdIn(Long timeId, List<Long> partidaIds);

    List<GestaoPartida> findByTimeIdAndPartidaExternaIdIn(Long timeId, List<Long> partidaExternaIds);

    /**
     * Jogos que já começaram, das duas origens, do mais recente para o mais antigo (ARENA-105).
     * Partida do app: agendada ou finalizada. Jogo registrado: do próprio time e não cancelado.
     * Busca um item a mais que a página para saber se há próxima.
     */
    @Query(value = """
            SELECT x.origem AS origem, x.id AS id
              FROM (
                    SELECT 'MATCH' AS origem, p.id AS id, p.data_hora AS data_hora
                      FROM partida p
                     WHERE (p.id_mandante = :timeId OR p.id_visitante = :timeId)
                       AND p.status IN ('AGENDADO', 'FINALIZADO')
                       AND p.data_hora <= CURRENT_TIMESTAMP
                    UNION ALL
                    SELECT 'MANUAL' AS origem, pe.id AS id, pe.data_hora_inicio AS data_hora
                      FROM partida_externa pe
                     WHERE pe.id_time = :timeId
                       AND pe.cancelada_em IS NULL
                       AND pe.data_hora_inicio <= CURRENT_TIMESTAMP
                   ) x
             ORDER BY x.data_hora DESC, x.id DESC
             LIMIT :limite OFFSET :deslocamento
            """, nativeQuery = true)
    List<JogoGestaoProjection> buscarJogosElegiveis(@Param("timeId") Long timeId,
                                                    @Param("limite") int limite,
                                                    @Param("deslocamento") int deslocamento);

    /**
     * Placar corrigido ou jogo cancelado (ARENA-105): a súmula publicada do jogo registrado volta para
     * revisão, porque os gols atribuídos podem não bater mais com o placar.
     */
    @Modifying(flushAutomatically = true)
    @Query(value = """
            UPDATE gestao_partida
               SET status = 'PENDENTE_CONCLUSAO',
                   etapa = 'OCORRENCIAS',
                   versao = versao + 1,
                   data_alteracao = CURRENT_TIMESTAMP
             WHERE id_partida_externa = :partidaExternaId
               AND status = 'PUBLICADO'
            """, nativeQuery = true)
    int reabrirSumulaPublicadaDoJogoRegistrado(@Param("partidaExternaId") Long partidaExternaId);
}
